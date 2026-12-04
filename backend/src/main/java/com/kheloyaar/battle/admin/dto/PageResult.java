package com.kheloyaar.battle.admin.dto;

import com.kheloyaar.battle.common.GameException;
import java.util.List;

/** Server-side pagination envelope used by every administrative list endpoint. */
public record PageResult<T>(List<T> items, int page, int size, long total) {
    public static final int MAX_SIZE = 100;

    public static int size(Integer requested) { return requested == null ? 25 : Math.max(1, Math.min(MAX_SIZE, requested)); }
    public static int page(Integer requested) {
        int page = requested == null ? 0 : requested;
        if (page < 0 || page > 10_000) throw GameException.bad("INVALID_PAGE", "Choose a valid page.");
        return page;
    }
}
