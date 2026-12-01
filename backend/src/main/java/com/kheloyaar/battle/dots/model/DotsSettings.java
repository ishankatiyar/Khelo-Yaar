package com.kheloyaar.battle.dots.model;

import com.kheloyaar.battle.common.GameException;
import java.util.Set;

public record DotsSettings(int rows, int columns, int turnSeconds) {
    public static DotsSettings defaults() { return new DotsSettings(6,6,0); }
    public void validate() {
        if (!Set.of(4,6,8).contains(rows) || !Set.of(4,6,8).contains(columns) || !Set.of(0,15,30,60).contains(turnSeconds))
            throw GameException.bad("INVALID_SETTINGS","Choose 4, 6 or 8 dots per side and no timer, 15, 30 or 60 seconds.");
    }
}
