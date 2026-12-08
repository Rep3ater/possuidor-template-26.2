package ladysnake.requiem.common.locki;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Shared command catalog and validation for the editor and server. */
public final class HomunculusProgram {
    public static final int MAX_LENGTH = 1024;
    public static final String DEFAULT = "return home";

    private HomunculusProgram() {}

    public enum Group { MOVEMENT, ITEMS, TARGETS, SIGNALS, LOGIC }

    private enum Argument { NONE, OPTIONAL_TEXT, TEXT, COORDINATES, SECONDS, HEALTH }

    public enum Command {
        HOME(Group.MOVEMENT, "return home", Argument.NONE, "", "home", "go home"),
        SET_HOME(Group.MOVEMENT, "set home"),
        GOTO(Group.MOVEMENT, "goto", Argument.COORDINATES, "0 64 0"),
        FOLLOW_OWNER(Group.MOVEMENT, "follow owner"),
        WAIT(Group.MOVEMENT, "wait"),
        WAIT_FOR(Group.MOVEMENT, "wait for", Argument.SECONDS, "5"),
        GUARD(Group.MOVEMENT, "guard"),
        APPROACH(Group.MOVEMENT, "approach target"),
        BACK_AWAY(Group.MOVEMENT, "back away"),

        FIND_ITEM(Group.ITEMS, "find item", Argument.OPTIONAL_TEXT, "minecraft:diamond"),
        PICKUP(Group.ITEMS, "pickup", Argument.OPTIONAL_TEXT, "", "pickup item"),
        TAKE(Group.ITEMS, "take item", Argument.NONE, "", "take"),
        DROP(Group.ITEMS, "drop item", Argument.NONE, "", "drop"),
        STORE(Group.ITEMS, "store chest", Argument.OPTIONAL_TEXT, "", "store"),
        STORE_AT(Group.ITEMS, "store at", Argument.COORDINATES, "0 64 0"),
        SWAP_HANDS(Group.ITEMS, "swap hands"),

        FIND_ENTITY(Group.TARGETS, "find entity", Argument.OPTIONAL_TEXT, "minecraft:zombie"),
        FIND_HOSTILE(Group.TARGETS, "find hostile"),
        WATCH(Group.TARGETS, "watch target", Argument.SECONDS, "5"),
        CLEAR_TARGET(Group.TARGETS, "clear target"),
        KILL(Group.TARGETS, "kill", Argument.OPTIONAL_TEXT, "", "kill entity"),
        STRIKE(Group.TARGETS, "strike target"),

        SAY(Group.SIGNALS, "say", Argument.TEXT, "Ready!"),
        REPORT(Group.SIGNALS, "report status"),
        ALERT(Group.SIGNALS, "alert owner", Argument.TEXT, "I need help!"),
        PING(Group.SIGNALS, "ping"),

        IF_HOLDING(Group.LOGIC, "if holding", Argument.OPTIONAL_TEXT, ""),
        IF_EMPTY(Group.LOGIC, "if empty hand"),
        IF_TARGET(Group.LOGIC, "if target"),
        IF_NO_TARGET(Group.LOGIC, "if no target"),
        IF_HEALTH(Group.LOGIC, "if health below", Argument.HEALTH, "50"),
        IF_OWNER_NEAR(Group.LOGIC, "if owner near"),
        IF_DAY(Group.LOGIC, "if day"),
        IF_NIGHT(Group.LOGIC, "if night"),
        IF_RAIN(Group.LOGIC, "if raining"),
        IF_HURT(Group.LOGIC, "if hurt"),
        RESTART(Group.LOGIC, "restart");

        public final Group group;
        public final String syntax;
        private final Argument argument;
        private final String example;
        private final List<String> aliases;

        Command(Group group, String syntax) {
            this(group, syntax, Argument.NONE, "");
        }

        Command(Group group, String syntax, Argument argument, String example, String... aliases) {
            this.group = group;
            this.syntax = syntax;
            this.argument = argument;
            this.example = example;
            this.aliases = List.of(aliases);
        }

        public String example() {
            return switch (argument) {
                case NONE -> syntax;
                case COORDINATES, SECONDS, HEALTH -> syntax + " " + example;
                case TEXT, OPTIONAL_TEXT -> example.isEmpty() ? syntax : syntax + ":" + example;
            };
        }

        public String key() {
            return "gui.requiem.marbas.command." + name().toLowerCase(Locale.ROOT);
        }

        private Error validate(String value) {
            return switch (argument) {
                case NONE, OPTIONAL_TEXT -> null;
                case TEXT -> value.isBlank() ? Error.TEXT : null;
                case COORDINATES -> coordinates(value) == null ? Error.COORDINATES : null;
                case SECONDS -> numberInRange(value, 1, 300) ? null : Error.SECONDS;
                case HEALTH -> numberInRange(value, 1, 100) ? null : Error.HEALTH;
            };
        }
    }

    public enum Error { UNKNOWN, TEXT, COORDINATES, SECONDS, HEALTH, NO_NEXT, LENGTH }

    public record Step(Command command, String argument) {}

    public record Problem(int index, Error error) {}

    private static final Command[] COMMANDS = Command.values();

    public static List<String> nodes(String source) {
        return Arrays.stream(source.split(";")).map(String::trim).filter(node -> !node.isEmpty()).toList();
    }

    public static Step parse(String raw) {
        String node = raw.trim();
        String lower = node.toLowerCase(Locale.ROOT);
        for (Command command : COMMANDS) {
            if (command.aliases.contains(lower)) return new Step(command, "");
        }
        for (Command command : COMMANDS) {
            if (lower.equals(command.syntax)) return new Step(command, "");
            boolean acceptsColon = command.argument == Argument.TEXT || command.argument == Argument.OPTIONAL_TEXT;
            if (command.argument != Argument.NONE && (lower.startsWith(command.syntax + " ")
                    || (acceptsColon && lower.startsWith(command.syntax + ":")))) {
                return new Step(command, node.substring(command.syntax.length() + 1).trim());
            }
        }
        return null;
    }

    public static Problem validate(String source) {
        if (source.length() > MAX_LENGTH) return new Problem(-1, Error.LENGTH);
        List<String> nodes = nodes(source);
        for (int i = 0; i < nodes.size(); i++) {
            Step step = parse(nodes.get(i));
            if (step == null) return new Problem(i, Error.UNKNOWN);
            Error error = step.command().validate(step.argument());
            if (error != null) return new Problem(i, error);
            if (i == nodes.size() - 1 && step.command().syntax.startsWith("if ")) {
                return new Problem(i, Error.NO_NEXT);
            }
        }
        return null;
    }

    public static boolean canRun(Step step) {
        return step != null && step.command().validate(step.argument()) == null;
    }

    public static int nextIndex(int current, int count, boolean skipNext) {
        return (current + (skipNext ? 2 : 1)) % count;
    }

    public static int[] coordinates(String value) {
        String[] parts = value.trim().split("\\s+");
        if (parts.length != 3) return null;
        try {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean numberInRange(String value, int min, int max) {
        try {
            int number = Integer.parseInt(value);
            return number >= min && number <= max;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}

