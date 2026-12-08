package ladysnake.requiem.common;

import ladysnake.requiem.common.locki.HomunculusProgram;
import ladysnake.requiem.common.locki.HomunculusProgram.Command;
import ladysnake.requiem.common.locki.HomunculusProgram.Error;
import ladysnake.requiem.common.locki.HomunculusProgram.Problem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HomunculusProgramTest {
    @Test
    void acceptsLegacyProgramsAndPreservesTheCaseOfArguments() {
        String program = "home;goto -12 64 4;find item:minecraft:diamond;pickup item;store chest;kill entity;say Ready: go!";
        assertNull(HomunculusProgram.validate(program));
        assertEquals(new HomunculusProgram.Step(Command.SAY, "Ready: go!"), HomunculusProgram.parse("SAY Ready: go!"));
        assertEquals(new HomunculusProgram.Step(Command.FIND_ENTITY, "minecraft:zombie"),
            HomunculusProgram.parse("find entity minecraft:zombie"));
        assertEquals(List.of("home", "wait"), HomunculusProgram.nodes("home; ; wait;"));
    }

    @Test
    void validatesEveryCommandExample() {
        for (Command command : Command.values()) {
            String example = command.example();
            assertEquals(command, HomunculusProgram.parse(example).command(), example);
            assertNull(HomunculusProgram.validate(example + "; wait for 2"), example);
        }
    }

    @Test
    void reportsInvalidArgumentsAtTheCorrectStep() {
        assertEquals(new Problem(1, Error.SECONDS), HomunculusProgram.validate("home; wait for 0"));
        assertEquals(new Problem(0, Error.SECONDS), HomunculusProgram.validate("watch target 301"));
        assertEquals(new Problem(0, Error.COORDINATES), HomunculusProgram.validate("store at 1 2"));
        assertEquals(new Problem(0, Error.HEALTH), HomunculusProgram.validate("if health below 101; return home"));
        assertEquals(new Problem(0, Error.NO_NEXT), HomunculusProgram.validate("if target; "));
        assertEquals(new Problem(0, Error.TEXT), HomunculusProgram.validate("alert owner:"));
        assertEquals(new Problem(0, Error.UNKNOWN), HomunculusProgram.validate("invalid"));
        assertEquals(new Problem(-1, Error.LENGTH), HomunculusProgram.validate("x".repeat(HomunculusProgram.MAX_LENGTH + 1)));
    }

    @Test
    void falseConditionsSkipOnlyTheNextStepAndWrapAtTheEnd() {
        assertEquals(2, HomunculusProgram.nextIndex(1, 5, false));
        assertEquals(3, HomunculusProgram.nextIndex(1, 5, true));
        assertEquals(0, HomunculusProgram.nextIndex(3, 5, true));
        assertEquals(0, HomunculusProgram.nextIndex(4, 5, false));
    }
}

