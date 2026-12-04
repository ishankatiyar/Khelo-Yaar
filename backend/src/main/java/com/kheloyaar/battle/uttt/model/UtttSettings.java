package com.kheloyaar.battle.uttt.model;

import com.kheloyaar.battle.common.GameException;
import java.util.Set;

public record UtttSettings(int turnSeconds) {
    public static UtttSettings defaults() { return new UtttSettings(30); }
    public void validate() {
        if (!Set.of(0,15,30,45,60,90).contains(turnSeconds))
            throw GameException.bad("INVALID_SETTINGS","Choose no timer, 15, 30, 45, 60 or 90 seconds.");
    }
}
