package com.rtms.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Entity
@Table(name = "club_holidays")
@Getter
@NoArgsConstructor
public class ClubHoliday {
    @Id
    @Column(name = "holiday_date")
    private LocalDate date;

    @Column(nullable = false, length = 120)
    private String name;

    public ClubHoliday(LocalDate date, String name) {
        this.date = date;
        this.name = name;
    }
}
