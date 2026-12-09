package com.rtms.repository;

import com.rtms.entity.ClubHoliday;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface ClubHolidayRepository extends JpaRepository<ClubHoliday, LocalDate> {}
