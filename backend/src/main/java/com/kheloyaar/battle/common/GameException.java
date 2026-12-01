package com.kheloyaar.battle.common;

import org.springframework.http.HttpStatus;

public class GameException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public GameException(HttpStatus status, String code, String message) {
        super(message); this.status = status; this.code = code;
    }
    public static GameException bad(String code, String message) { return new GameException(HttpStatus.BAD_REQUEST, code, message); }
    public static GameException denied() { return new GameException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission for this room or action."); }
    public static GameException missing() { return new GameException(HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "This room has expired or does not exist."); }
}
