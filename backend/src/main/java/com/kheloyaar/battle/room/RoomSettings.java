package com.kheloyaar.battle.room;

import jakarta.validation.constraints.*;

public record RoomSettings(@Min(1) @Max(15) int questionsPerRound,
        @Min(5) @Max(30) int questionSeconds,
        @Min(2) @Max(20) int maxPlayers,
        @NotBlank @Pattern(regexp="MIXED|PRAANDHAN|MANGALACHARAN|NARAYAN_KAVACH") String category) {
    public static RoomSettings defaults() { return new RoomSettings(10, 15, 20, "MIXED"); }
}
