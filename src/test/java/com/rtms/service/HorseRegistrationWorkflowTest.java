package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.SaveHorseRequest;
import com.rtms.dto.request.AdmissionExamRequest;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import com.rtms.support.SignedContractFixture;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
class HorseRegistrationWorkflowTest {
    @Autowired HorseService service;
    @Autowired AdmissionService admissionService;
    @Autowired HorseRepository horses;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired StallRepository stalls;
    @Autowired HorseAdmissionRepository admissions;
    @Autowired OwnerProfileRepository profiles;
    @Autowired HorseDocumentRepository documents;
    @Autowired com.rtms.repository.VetShiftRepository shifts;
    @Autowired StallAssignmentRepository assignments;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager transactionManager;

    private AuthUser principal(User user) {
        return new AuthUser(user.getId(), user.getEmail(), user.getRole().getCode(), Set.of(), false,
                "test", Instant.now().plusSeconds(600));
    }

    private User owner() {
        User owner = users.saveAndFlush(User.builder().role(roles.findByCode(RoleCode.HORSE_OWNER).orElseThrow())
                .fullName("Owner workflow").email("workflow-" + UUID.randomUUID() + "@rtms.local")
                .passwordHash("unused").active(true).emailVerified(true).mustChangePassword(false).build());
        profiles.save(OwnerProfile.builder().user(owner).address("Địa chỉ test").taxCode("1000000042").build());
        return owner;
    }

    private void addDocument(Long horseId) {
        documents.save(HorseDocument.builder().horse(horses.getReferenceById(horseId))
                .docType(DocumentType.OWNERSHIP_PROOF).fileUrl("https://res.cloudinary.com/test/paper.pdf")
                .publicId("paper").resourceType("raw").fileName("paper.pdf").build());
    }

    private AuthUser manager() {
        return principal(users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow());
    }

    private SaveHorseRequest request(String name, Long ownerId, boolean external) {
        return new SaveHorseRequest(name, HorseBreed.THOROUGHBRED, null, HorseSex.MALE,
                null, null, null, null, null, external, ownerId, null, null);
    }

    private long draft(AuthUser owner) {
        return service.create(request("Owner horse", null, false), owner).id();
    }

    private long submitted(AuthUser owner) {
        long id = draft(owner);
        horses.findById(id).orElseThrow().setPhotoUrl("https://res.cloudinary.com/test/horse.png");
        addDocument(id);
        horses.flush();
        service.submit(id, owner);
        return id;
    }

    @Test
    void managerCreatesForAnOwnerAndOwnersCannotImpersonateAnotherOwner() {
        AuthUser owner = principal(owner());
        assertThat(service.create(request("Own horse", null, false), owner).ownerId()).isEqualTo(owner.id());
        assertThat(service.create(request("Admin horse", owner.id(), false), manager()).ownerId())
                .isEqualTo(owner.id());
        assertThatThrownBy(() -> service.create(request("Missing owner", null, false), manager()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
        assertThatThrownBy(() -> service.create(request("Spoofed owner", owner().getId(), false), owner))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(403));
        assertThatThrownBy(() -> service.create(request("External", null, true), owner)).isInstanceOf(ApiException.class);
    }

    @Test
    void submissionNeedsPhotoAndFreezesContentAndAssetsUntilRejected() {
        AuthUser owner = principal(owner());
        long id = draft(owner);
        assertThatThrownBy(() -> service.submit(id, owner)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(400));
        assertThatThrownBy(() -> service.submit(id, principal(owner()))).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(403));
        horses.findById(id).orElseThrow().setPhotoUrl("https://res.cloudinary.com/test/photo.png");
        addDocument(id);
        assertThat(service.submit(id, owner).registrationStatus()).isEqualTo(HorseRegistrationStatus.SUBMITTED);
        assertThatThrownBy(() -> service.update(id, request("Changed", null, false), owner)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.deletePhoto(id, owner)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.delete(id, owner)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.update(id, request("Admin changed", owner.id(), false), manager()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(409));
    }

    @Test
    void rejectionRequiresReasonAndOwnerCanCorrectAndResubmit() {
        AuthUser owner = principal(owner());
        long id = submitted(owner);
        assertThatThrownBy(() -> service.reject(id, " ", manager())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.reject(id, "No", owner)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(403));
        var rejected = service.reject(id, "Ảnh chưa rõ", manager());
        assertThat(rejected.registrationStatus()).isEqualTo(HorseRegistrationStatus.REJECTED);
        assertThat(rejected.reviewReason()).isEqualTo("Ảnh chưa rõ");
        assertThat(service.update(id, request("Corrected", null, false), owner).name()).isEqualTo("Corrected");
        var resubmitted = service.submit(id, owner);
        assertThat(resubmitted.registrationStatus()).isEqualTo(HorseRegistrationStatus.SUBMITTED);
        assertThat(resubmitted.reviewReason()).isNull();
        assertThat(resubmitted.reviewedById()).isNull();
    }

    @Test
    void aNegativeExamBlocksAdmission() {
        long id = submitted(principal(owner()));
        examine(id, false);
        var stall = stalls.findAvailableForAdmission().getFirst();
        assertThatThrownBy(() -> service.approve(id, stall.getId(), manager())).isInstanceOf(ApiException.class);
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(horses.findById(id).orElseThrow().getStall()).isNull();
    }

    private long examine(long id, boolean cleared) {
        var today = java.time.LocalDate.now();
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var morning = com.rtms.entity.enums.ShiftType.MORNING;
        if (!shifts.existsByVet_IdAndShiftDateAndShiftType(vet.getId(), today, morning)) {
            shifts.save(new com.rtms.entity.VetShift(vet, today, morning));
        }
        service.referToVet(id, new ScheduleArrivalRequest(today, null, null, morning), manager());
        var admission = admissions.findFirstByHorse_IdOrderByIdDesc(id).orElseThrow();
        admissionService.checkPapers(manager(), admission.getId(), new PapersCheckRequest(null, true));
        admissionService.recordExam(principal(users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow()),
                admission.getId(), new AdmissionExamRequest(null, "Exam", HealthStatus.ELIGIBLE, true, null, null, cleared,
                        null, null, null, null, null, null));
        if (cleared) SignedContractFixture.persist(em, admission, users.getReferenceById(manager().id()));
        return id;
    }

    @Test
    void approvalRequiresAvailableStallAndRecordsAdmissionAndAssignment() {
        AuthUser owner = principal(owner());
        long id = submitted(owner);
        Stall stall = stalls.findAvailableForAdmission().getFirst();
        examine(id, true);
        stall.setStatus(StallStatus.MAINTENANCE);
        assertThatThrownBy(() -> service.approve(id, stall.getId(), manager())).isInstanceOf(ApiException.class);
        assertThat(horses.findById(id).orElseThrow().getRegistrationStatus()).isEqualTo(HorseRegistrationStatus.SUBMITTED);
        assertThat(horses.findById(id).orElseThrow().getStall()).isNull();
        stall.setStatus(StallStatus.RESERVED);
        var approved = service.approve(id, stall.getId(), manager());
        assertThat(approved.registrationStatus()).isEqualTo(HorseRegistrationStatus.APPROVED);
        assertThat(approved.lifeStatus()).isEqualTo(LifeStatus.ACTIVE);
        assertThat(approved.stallId()).isEqualTo(stall.getId());
        assertThat(approved.warnings()).anyMatch(w -> w.contains("Chưa có mẫu chăm sóc dự phòng"));
        assertThat(stall.getStatus()).isEqualTo(StallStatus.OCCUPIED);
        assertThat(admissions.findAll()).anySatisfy(a -> {
            assertThat(a.getHorse().getId()).isEqualTo(id);
            assertThat(a.getStatus()).isEqualTo(AdmissionStatus.ADMITTED);
            assertThat(a.isPapersChecked()).isTrue();
            assertThat(a.getExamRecord().getApprovedForAdmission()).isTrue();
        });
        assertThat(assignments.findAll()).anySatisfy(a -> {
            assertThat(a.getHorse().getId()).isEqualTo(id);
            assertThat(a.getStall().getId()).isEqualTo(stall.getId());
            assertThat(a.getMovedOutAt()).isNull();
        });
        assertThat(service.availableStalls(manager())).noneMatch(s -> s.id().equals(stall.getId()));
        assertThatThrownBy(() -> service.approve(id, stall.getId(), manager())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.reject(id, "Late rejection", manager())).isInstanceOf(ApiException.class);
    }

    @Test
    void draftVisibilityIsLimitedToItsOwner() {
        AuthUser owner = principal(owner());
        long id = draft(owner);
        AuthUser trainer = principal(users.findByEmailIgnoreCase("trainer@rtms.local").orElseThrow());
        assertThatThrownBy(() -> service.get(id, trainer)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(403));
        assertThat(service.list(trainer, null, null, null, null, 0, 20).items()).noneMatch(h -> h.id().equals(id));
        assertThat(service.list(manager(), null, null, HorseRegistrationStatus.DRAFT, null, 0, 20).items()).isEmpty();
        assertThat(service.list(owner, null, null, HorseRegistrationStatus.DRAFT, null, 0, 20).items())
                .anyMatch(h -> h.id().equals(id));
        assertThat(service.list(principal(owner()), null, null, null, null, 0, 20).items()).noneMatch(h -> h.id().equals(id));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentApprovalsCannotPutTwoHorsesInTheSameStall() throws Exception {
        var tx = new TransactionTemplate(transactionManager);
        record Fixture(long first, long second, int stall, int area, long owner) {}
        Fixture fixture = tx.execute(status -> {
            User owner = owner(); AuthUser principal = principal(owner);
            var area = StableArea.builder().name("Concurrency-" + UUID.randomUUID()).build(); em.persist(area);
            var stall = stalls.saveAndFlush(Stall.builder().area(area).code("C-" + UUID.randomUUID().toString().substring(0, 8)).build());
            return new Fixture(examine(submitted(principal), true), examine(submitted(principal), true),
                    stall.getId(), area.getId(), owner.getId());
        });
        AuthUser manager = tx.execute(status -> manager());
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var futures = List.of(fixture.first(), fixture.second()).stream().map(id -> pool.submit(() -> {
                start.await();
                try { tx.execute(status -> service.approve(id, fixture.stall(), manager)); return 200; }
                catch (ApiException e) { return e.getStatus().value(); }
            })).toList();
            start.countDown();
            assertThat(List.of(futures.get(0).get(20, TimeUnit.SECONDS), futures.get(1).get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            tx.executeWithoutResult(status -> {
                var registered = horses.findAllById(List.of(fixture.first(), fixture.second()));
                assertThat(registered).filteredOn(h -> h.getRegistrationStatus() == HorseRegistrationStatus.APPROVED).hasSize(1);
                assertThat(registered).filteredOn(h -> h.getRegistrationStatus() == HorseRegistrationStatus.SUBMITTED).hasSize(1);
                assertThat(stalls.findById(fixture.stall()).orElseThrow().getStatus()).isEqualTo(StallStatus.OCCUPIED);
                var admitted = registered.stream().filter(h -> h.getRegistrationStatus() == HorseRegistrationStatus.APPROVED)
                        .findFirst().orElseThrow();
                var hoofChecks = em.createQuery("""
                                select c from PreventiveCare c where c.horse.id in :ids and c.hoofCheckDay is not null
                                """, PreventiveCare.class)
                        .setParameter("ids", List.of(fixture.first(), fixture.second())).getResultList();
                assertThat(hoofChecks).singleElement().satisfies(c -> {
                    assertThat(c.getHorse().getId()).isEqualTo(admitted.getId());
                    assertThat(c.getHoofCheckDay()).isEqualTo(admitted.getAdmittedAt());
                });
            });
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
            tx.executeWithoutResult(status -> {
                var ids = List.of(fixture.first(), fixture.second());
                em.createQuery("delete from PreventiveCare c where c.horse.id in :ids").setParameter("ids", ids).executeUpdate();
                SignedContractFixture.deleteForHorses(em, ids);
                em.createQuery("delete from HorseAdmission a where a.horse.id in :ids").setParameter("ids", ids).executeUpdate();
                em.createQuery("delete from StallAssignment a where a.horse.id in :ids").setParameter("ids", ids).executeUpdate();
                em.createQuery("delete from MedicalRecord m where m.horse.id in :ids").setParameter("ids", ids).executeUpdate();
                em.createQuery("delete from HorseDocument d where d.horse.id in :ids").setParameter("ids", ids).executeUpdate();
                em.createQuery("delete from Notification n where n.user.id = :id").setParameter("id", fixture.owner()).executeUpdate();
                em.createQuery("delete from Horse h where h.id in :ids").setParameter("ids", ids).executeUpdate();
                em.createQuery("delete from Stall s where s.id = :id").setParameter("id", fixture.stall()).executeUpdate();
                em.createQuery("delete from StableArea a where a.id = :id").setParameter("id", fixture.area()).executeUpdate();
                em.createQuery("delete from OwnerProfile p where p.userId = :id").setParameter("id", fixture.owner()).executeUpdate();
                em.createQuery("delete from User u where u.id = :id").setParameter("id", fixture.owner()).executeUpdate();
            });
        }
    }
}
