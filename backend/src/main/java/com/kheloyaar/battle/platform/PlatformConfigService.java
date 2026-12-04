package com.kheloyaar.battle.platform;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.platform.GameCatalog.GameDefinition;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Persistent, administrator-controlled availability and default settings. Reads are served from an in-memory
 * snapshot (gameplay never waits on the database); writes go to PostgreSQL first and then replace the snapshot.
 */
@Service
public class PlatformConfigService {
    public enum GameStatus { ENABLED, DISABLED, MAINTENANCE, COMING_SOON }

    public record GameConfig(String gameType, GameStatus status, boolean featured, int displayOrder,
            String maintenanceMessage, Map<String,Object> settings) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final BattleProperties properties;
    private final Clock clock;
    private final Map<String,GameConfig> games = new ConcurrentHashMap<>();
    private volatile PlatformSettings settings;

    public PlatformConfigService(JdbcTemplate jdbc, ObjectMapper json, BattleProperties properties, Clock clock) {
        this.jdbc = jdbc; this.json = json; this.properties = properties; this.clock = clock;
        this.settings = PlatformSettings.defaults(properties.reconnectSeconds(), properties.emptyRoomSeconds(), properties.roomIdleSeconds(), properties.maxPlayers());
        for (var g : GameCatalog.all()) games.put(g.type(), defaults(g));
    }

    private static GameConfig defaults(GameDefinition g) {
        return new GameConfig(g.type(), GameStatus.ENABLED, false, g.defaultOrder(), null, g.defaults());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void load() {
        try {
            for (var row : jdbc.queryForList("SELECT game_type,status,featured,display_order,maintenance_message,settings::text AS settings FROM game_configurations")) {
                var type = (String) row.get("game_type");
                var def = GameCatalog.find(type);
                if (def.isEmpty()) continue; // a retired game: keep the row, ignore it
                Map<String,Object> stored = json.readValue((String) row.get("settings"), new TypeReference<>() {});
                games.put(type, new GameConfig(type, GameStatus.valueOf((String) row.get("status")), (Boolean) row.get("featured"),
                        ((Number) row.get("display_order")).intValue(), (String) row.get("maintenance_message"), merge(def.get(), stored)));
            }
            var rows = jdbc.queryForList("SELECT settings::text FROM platform_settings WHERE id=1", String.class);
            if (!rows.isEmpty()) settings = json.readValue(rows.getFirst(), PlatformSettings.class).validated();
        } catch (Exception e) {
            // Defaults keep every game playable if configuration cannot be read; the error is surfaced in System Health.
            LoggerFactory.getLogger(getClass()).error("Platform configuration could not be loaded; using defaults", e);
        }
    }

    /** Stored values win over catalog defaults, but only for keys the game still supports. */
    private static Map<String,Object> merge(GameDefinition def, Map<String,Object> stored) {
        var result = new LinkedHashMap<>(def.defaults());
        stored.forEach((k, v) -> { if (result.containsKey(k)) result.put(k, v); });
        return Collections.unmodifiableMap(result);
    }

    public PlatformSettings settings() { return settings; }
    public GameConfig game(String type) {
        var config = games.get(type);
        if (config == null) throw new GameException(org.springframework.http.HttpStatus.NOT_FOUND, "GAME_NOT_FOUND", "Unknown game.");
        return config;
    }
    public List<GameConfig> games() {
        return GameCatalog.all().stream().map(g -> games.get(g.type()))
                .sorted(Comparator.comparingInt(GameConfig::displayOrder).thenComparing(GameConfig::gameType)).toList();
    }

    public synchronized GameConfig updateStatus(String type, GameStatus status, Boolean featured, Integer order, String message) {
        var current = game(type);
        if (status == null) status = current.status();
        if (order != null && (order < 0 || order > 99)) throw GameException.bad("INVALID_ORDER", "Display order must be between 0 and 99.");
        String clean = message == null ? current.maintenanceMessage() : message.strip();
        if (clean != null && clean.isEmpty()) clean = null;
        if (clean != null && (clean.length() > 240 || clean.chars().anyMatch(c -> c < 0x20)))
            throw GameException.bad("INVALID_MESSAGE", "Use plain text of at most 240 characters for the maintenance message.");
        var next = new GameConfig(type, status, featured == null ? current.featured() : featured, order == null ? current.displayOrder() : order, clean, current.settings());
        save(next);
        return next;
    }

    public synchronized GameConfig updateSettings(String type, Map<String,Object> changes) {
        var def = GameCatalog.require(type);
        var current = game(type);
        if (changes == null || changes.isEmpty()) throw GameException.bad("INVALID_SETTINGS", "No settings were supplied.");
        var merged = new LinkedHashMap<>(current.settings());
        for (var entry : changes.entrySet()) {
            var spec = def.settings().stream().filter(s -> s.key().equals(entry.getKey())).findFirst()
                    .orElseThrow(() -> GameException.bad("UNSUPPORTED_SETTING", "This game does not support the setting '" + entry.getKey() + "'."));
            merged.put(spec.key(), coerce(spec, entry.getValue()));
        }
        validateCombination(def, merged);
        var next = new GameConfig(type, current.status(), current.featured(), current.displayOrder(), current.maintenanceMessage(), Collections.unmodifiableMap(merged));
        save(next);
        return next;
    }

    private static Object coerce(GameCatalog.SettingSpec spec, Object value) {
        if (spec.multiple()) {
            if (!(value instanceof List<?> list) || list.isEmpty()) throw GameException.bad("INVALID_SETTINGS", spec.label() + " needs at least one option.");
            var picked = new ArrayList<Object>();
            for (var option : spec.options()) if (list.stream().anyMatch(v -> same(option, v))) picked.add(option);
            if (picked.size() != new HashSet<>(list.stream().map(String::valueOf).toList()).size())
                throw GameException.bad("INVALID_SETTINGS", spec.label() + " contains an unsupported option.");
            return List.copyOf(picked);
        }
        return spec.options().stream().filter(o -> same(o, value)).findFirst()
                .orElseThrow(() -> GameException.bad("INVALID_SETTINGS", "Choose a supported value for " + spec.label().toLowerCase(Locale.ROOT) + "."));
    }
    private static boolean same(Object option, Object value) { return value != null && String.valueOf(option).equals(String.valueOf(value)); }

    /** Defaults must be inside their own allowed sets so a host is never pre-selected into a rejected value. */
    private static void validateCombination(GameDefinition def, Map<String,Object> s) {
        if (s.containsKey("allowedDifficulties") && !((List<?>) s.get("allowedDifficulties")).contains(s.get("difficulty")))
            throw GameException.bad("INVALID_SETTINGS", "The default difficulty must be one of the supported difficulty levels.");
        if (s.containsKey("allowedBoardSizes") && !((List<?>) s.get("allowedBoardSizes")).contains(s.get("boardSize")))
            throw GameException.bad("INVALID_SETTINGS", "The default board size must be one of the supported board sizes.");
        if (s.containsKey("allowedTurnSeconds") && !((List<?>) s.get("allowedTurnSeconds")).contains(s.get("turnSeconds")))
            throw GameException.bad("INVALID_SETTINGS", "The default turn timer must be one of the supported timer options.");
    }

    private void save(GameConfig c) {
        try {
            jdbc.update("""
                    INSERT INTO game_configurations(game_type,status,featured,display_order,maintenance_message,settings,updated_at) VALUES(?,?,?,?,?,?::jsonb,?)
                    ON CONFLICT(game_type) DO UPDATE SET status=EXCLUDED.status,featured=EXCLUDED.featured,display_order=EXCLUDED.display_order,
                    maintenance_message=EXCLUDED.maintenance_message,settings=EXCLUDED.settings,updated_at=EXCLUDED.updated_at""",
                    c.gameType(), c.status().name(), c.featured(), c.displayOrder(), c.maintenanceMessage(), json.writeValueAsString(c.settings()), Timestamp.from(clock.instant()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
        games.put(c.gameType(), c);
    }

    public synchronized PlatformSettings updateSettings(PlatformSettings next) {
        var valid = next.validated();
        try {
            jdbc.update("INSERT INTO platform_settings(id,settings,updated_at) VALUES(1,?::jsonb,?) ON CONFLICT(id) DO UPDATE SET settings=EXCLUDED.settings,updated_at=EXCLUDED.updated_at",
                    json.writeValueAsString(valid), Timestamp.from(clock.instant()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
        settings = valid;
        return valid;
    }

    /** Effective cap combining the platform-wide limit, the game's own cap and the deployment limit. */
    public int capacityLimit(String type) {
        int gameCap = ((Number) game(type).settings().getOrDefault("maxPlayers", 20)).intValue();
        return Math.min(Math.min(gameCap, settings.maxRoomCapacity()), Math.min(20, properties.maxPlayers()));
    }

    @SuppressWarnings("unchecked")
    public List<Object> allowed(String type, String key) {
        var value = game(type).settings().get(key);
        return value instanceof List<?> list ? (List<Object>) list : List.of();
    }
}
