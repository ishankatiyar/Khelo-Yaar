package com.kheloyaar.battle.platform;

import java.util.*;

/**
 * The platform's game registry. Every playable game registers one definition here; administration,
 * analytics and public availability are all driven from this list, so a new game appears everywhere
 * once it is added. Only settings the game's engine genuinely supports are declared.
 */
public final class GameCatalog {
    public enum Kind { QUIZ, TURN_BASED }

    /** One administrator-tunable option. Values are always chosen from a fixed list (never free text). */
    public record SettingSpec(String key, String label, String help, boolean multiple, List<Object> options) {}

    public record GameDefinition(String type, String name, String slug, Kind kind, int minPlayers, int maxPlayers,
            int defaultOrder, Map<String,Object> defaults, List<SettingSpec> settings) {
        public boolean quiz() { return kind == Kind.QUIZ; }
    }

    private static final List<Object> PLAYER_CAPS = List.of(2, 4, 6, 8, 10, 12, 15, 20);
    private static final List<Object> DIFFICULTIES = List.of("EASY", "MEDIUM", "HARD", "MIXED");

    private static GameDefinition quiz(String type, String name, String slug, int order, List<Object> questionCounts,
            List<Object> seconds, int defaultCount, int defaultSeconds, boolean difficulty) {
        var defaults = new LinkedHashMap<String,Object>();
        defaults.put("questionsPerRound", defaultCount);
        defaults.put("questionSeconds", defaultSeconds);
        defaults.put("maxPlayers", 20);
        var specs = new ArrayList<SettingSpec>(List.of(
                new SettingSpec("questionsPerRound", "Default questions per round", "Pre-selected in the host's room form.", false, questionCounts),
                new SettingSpec("questionSeconds", "Default seconds per question", "Pre-selected answer window.", false, seconds),
                new SettingSpec("maxPlayers", "Maximum room capacity", "Hard cap enforced by the server for new rooms and settings changes.", false, PLAYER_CAPS)));
        if (difficulty) {
            defaults.put("difficulty", "MIXED");
            defaults.put("allowedDifficulties", List.of("EASY", "MEDIUM", "HARD", "MIXED"));
            specs.add(new SettingSpec("difficulty", "Default difficulty", "Pre-selected difficulty.", false, DIFFICULTIES));
            specs.add(new SettingSpec("allowedDifficulties", "Supported difficulty levels", "Difficulties hosts may choose. Enforced by the server.", true, DIFFICULTIES));
        }
        return new GameDefinition(type, name, slug, Kind.QUIZ, 2, 20, order, Map.copyOf(defaults), List.copyOf(specs));
    }

    private static final List<GameDefinition> GAMES = List.of(
            new GameDefinition("CODE_BREAKER","Code Breaker","code-breaker",Kind.TURN_BASED,2,2,5,
                Map.of("difficulty","CLASSIC","allowedDifficulties",List.of("EASY","CLASSIC","HARD","EXPERT"),"turnSeconds",30,"allowedTurnSeconds",List.of(0,15,30,45,60),"maxTurns",15,"selectionMode","MANUAL"),
                List.of(new SettingSpec("difficulty","Default difficulty","Code length for new rooms.",false,List.of("EASY","CLASSIC","HARD","EXPERT")),
                    new SettingSpec("allowedDifficulties","Supported difficulties","Enforced on room creation and settings.",true,List.of("EASY","CLASSIC","HARD","EXPERT")),
                    new SettingSpec("turnSeconds","Default turn timer","0 means no timer.",false,List.of(0,15,30,45,60)),
                    new SettingSpec("allowedTurnSeconds","Turn timer options","Enforced by the server.",true,List.of(0,15,30,45,60)),
                    new SettingSpec("maxTurns","Maximum turns per player","Default equal opportunity limit.",false,List.of(10,15,20,30)),
                    new SettingSpec("selectionMode","Secret selection","Players choose or server generates.",false,List.of("MANUAL","RANDOM")))),
            quiz("RAPID_FIRE", "Rapid Fire", "rapid-fire", 0, List.of(5, 8, 10, 12, 15, 20), List.of(5, 10, 15, 20, 30), 10, 10, true),
            quiz("MATHS_MAYHEM", "Maths Mayhem", "maths-mayhem", 1, List.of(5, 8, 10, 12, 15), List.of(5, 10, 15, 20, 30, 45, 60), 10, 15, true),
            new GameDefinition("DOTS_AND_BOXES", "Dots & Boxes", "dots-and-boxes", Kind.TURN_BASED, 2, 2, 2,
                    Map.of("boardSize", 6, "allowedBoardSizes", List.of(4, 6, 8), "turnSeconds", 0, "allowedTurnSeconds", List.of(0, 15, 30, 60)),
                    List.of(new SettingSpec("boardSize", "Default board size", "Dots per side pre-selected for new rooms.", false, List.of(4, 6, 8)),
                            new SettingSpec("allowedBoardSizes", "Supported board sizes", "Board sizes hosts may choose. Enforced by the server.", true, List.of(4, 6, 8)),
                            new SettingSpec("turnSeconds", "Default turn timer", "Seconds per turn (0 = no timer).", false, List.of(0, 15, 30, 60)),
                            new SettingSpec("allowedTurnSeconds", "Turn timer options", "Timers hosts may choose. Enforced by the server.", true, List.of(0, 15, 30, 60)))),
            quiz("BHAJAN_BATTLE", "Bhajan Battle", "bhajan-battle", 3, List.of(5, 8, 10, 12, 15), List.of(5, 10, 15, 20, 30), 10, 15, false),
            new GameDefinition("ULTIMATE_TIC_TAC_TOE", "Ultimate Tic-Tac-Toe", "ultimate-tic-tac-toe", Kind.TURN_BASED, 2, 2, 4,
                    Map.of("turnSeconds", 30, "allowedTurnSeconds", List.of(0, 15, 30, 45, 60, 90)),
                    List.of(new SettingSpec("turnSeconds", "Default turn timer", "Seconds per turn (0 = no timer).", false, List.of(0, 15, 30, 45, 60, 90)),
                            new SettingSpec("allowedTurnSeconds", "Turn timer options", "Timers hosts may choose. Enforced by the server.", true, List.of(0, 15, 30, 45, 60, 90)))));

    private static final Map<String,GameDefinition> BY_TYPE = GAMES.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(GameDefinition::type, g -> g));

    private GameCatalog() {}
    public static List<GameDefinition> all() { return GAMES; }
    public static Optional<GameDefinition> find(String type) { return Optional.ofNullable(type == null ? null : BY_TYPE.get(type)); }
    public static GameDefinition require(String type) {
        return find(type).orElseThrow(() -> new com.kheloyaar.battle.common.GameException(org.springframework.http.HttpStatus.NOT_FOUND, "GAME_NOT_FOUND", "Unknown game."));
    }
    public static String name(String type) { return find(type).map(GameDefinition::name).orElse(type); }
}
