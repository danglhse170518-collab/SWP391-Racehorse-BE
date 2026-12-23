package com.rtms.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "horse_code_counter")
public class HorseCodeCounter {
    @Id
    private int id;
    private long lastNumber;

    protected HorseCodeCounter() {}

    public HorseCodeCounter(long lastNumber) {
        this.id = 1;
        this.lastNumber = lastNumber;
    }

    public long increment() {
        return ++lastNumber;
    }
}
