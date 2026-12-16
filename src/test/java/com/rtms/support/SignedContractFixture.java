package com.rtms.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rtms.entity.AdmissionContract;
import com.rtms.entity.ContractSignature;
import com.rtms.entity.ContractTerms;
import com.rtms.entity.ContractVersion;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.User;
import com.rtms.entity.enums.ContractSignerRole;
import com.rtms.entity.enums.ContractStatus;
import com.rtms.service.ContractDocument;
import jakarta.persistence.EntityManager;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;

/** Persists completed signing prerequisites in tests focused on stall assignment and queueing. */
public final class SignedContractFixture {

    private SignedContractFixture() {}

    public static void persist(EntityManager em, HorseAdmission admission, User manager) {
        LocalDateTime signedAt = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        LocalDate today = signedAt.toLocalDate();
        User owner = admission.getHorse().getOwner();
        var contract = AdmissionContract.builder().admission(admission).owner(owner).representative(manager)
                .status(ContractStatus.SIGNED).currentVersion(1).signedAt(signedAt).build();
        em.persist(contract);

        var terms = new ContractTerms("Câu lạc bộ thử nghiệm", today, today.plusMonths(6), today.plusDays(5),
                BigDecimal.ZERO, BigDecimal.ZERO, "Chăm sóc thú y theo thỏa thuận", "Thanh toán theo thỏa thuận",
                "CLB chăm sóc ngựa", "Chủ ngựa phối hợp chăm sóc", "Phân chia theo thỏa thuận",
                true, BigDecimal.valueOf(5_000_000), "Nguyễn Văn An", "0901234567", "Bàn giao ngựa");
        var horse = admission.getHorse();
        String snapshot = snapshotJson(new ContractDocument.Snapshot(terms, party(manager), party(owner),
                new ContractDocument.HorseInfo(horse.getId(), horse.getCode(), horse.getName(), horse.getMicrochipId())));
        String contentHash = sha256(snapshot.getBytes(StandardCharsets.UTF_8));
        byte[] pdf = storedPdf();
        var version = ContractVersion.builder().contract(contract).versionNumber(1).terms(terms).snapshotJson(snapshot)
                .contentHash(contentHash).pdf(pdf).pdfHash(sha256(pdf)).build();
        em.persist(version);
        persistSignature(em, version, owner, ContractSignerRole.OWNER, signedAt);
        persistSignature(em, version, manager, ContractSignerRole.CLUB_REPRESENTATIVE, signedAt);
    }

    private static ContractDocument.Party party(User user) {
        return new ContractDocument.Party(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(), null);
    }

    private static String snapshotJson(ContractDocument.Snapshot snapshot) {
        try {
            return new ObjectMapper().registerModule(new JavaTimeModule()).writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void persistSignature(EntityManager em, ContractVersion version, User user, ContractSignerRole role,
                                         LocalDateTime signedAt) {
        em.persist(ContractSignature.builder().version(version).signer(user).signerRole(role)
                .signerName(user.getFullName()).signatureImage(ContractTestSupport.signaturePng())
                .signedAt(signedAt).confirmedAt(signedAt).acceptedTerms("[\"RESPONSIBILITIES\",\"COMPENSATION\",\"CONTRACT\"]")
                .contentHash(version.getContentHash()).build());
    }

    public static void deleteForHorses(EntityManager em, List<Long> ids) {
        var contracts = em.createQuery("""
                        select c.id from AdmissionContract c where c.admission.horse.id in :ids
                        """, Long.class).setParameter("ids", ids).getResultList();
        if (contracts.isEmpty()) return;
        em.createQuery("""
                        delete from ContractSignature s where s.version.id in
                        (select v.id from ContractVersion v where v.contract.id in :ids)
                        """).setParameter("ids", contracts).executeUpdate();
        em.createQuery("delete from ContractVersion v where v.contract.id in :ids")
                .setParameter("ids", contracts).executeUpdate();
        em.createQuery("delete from AdmissionContract c where c.id in :ids")
                .setParameter("ids", contracts).executeUpdate();
    }

    private static byte[] storedPdf() {
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
