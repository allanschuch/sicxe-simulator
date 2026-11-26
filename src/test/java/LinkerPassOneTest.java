import java.util.List;
import loader.LinkerPassOne;
import loader.ObjectProgramReader;
import model.hardware.Memory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LinkerPassOneTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final LinkerPassOne pass = new LinkerPassOne();

    @Test
    void allocatesMultipleSectionsAndRelocatesDefinitions() {
        var main = reader.readModule("HMAIN  001000000030\nDFIRST 000004\nRLATER \nE001000\n");
        var sub = reader.readModule("HSUB   000000000010\nDLATER 000005\nE\n");

        var result = pass.prepare(List.of(main, sub), 0x4000);
        assertEquals(0x4000, result.sections().get(0).address());
        assertEquals(0x4030, result.sections().get(1).address());
        assertEquals(0x4004, result.symbols().find("FIRST").orElseThrow().value());
        assertEquals(0x4035, result.symbols().find("LATER").orElseThrow().value());
        assertEquals("SUB", result.symbols().find("LATER").orElseThrow().controlSection());
        assertEquals(0x10, result.symbols().find("SUB").orElseThrow().length());
    }

    @Test
    void rejectsDuplicateSectionAndExternalNames() {
        var main = reader.readModule("HMAIN  000000000003\nDVALUE 000000\nE\n");
        var sameSection = reader.readModule("HMAIN  000000000001\nE\n");
        var sameSymbol = reader.readModule("HSUB   000000000001\nDVALUE 000000\nE\n");
        var nameCollision = reader.readModule("HVALUE 000000000001\nE\n");
        for (var duplicate : List.of(sameSection, sameSymbol, nameCollision)) {
            assertTrue(assertThrows(IllegalArgumentException.class,
                    () -> pass.prepare(List.of(main, duplicate), 0)).getMessage().contains("ERR_DUPLICATE_SYMBOL"));
        }
    }

    @Test
    void validatesMemoryLimitsAndDefinitionOffsets() {
        var main = reader.readModule("HMAIN  000000000002\nE\n");
        var sub = reader.readModule("HSUB   000000000001\nE\n");
        var invalidDefinition = reader.readModule("HBAD   000000000002\nDVALUE 000003\nE\n");

        var fits = pass.prepare(List.of(main, sub), Memory.MAX_MEMORY_SIZE - 3);
        assertEquals(Memory.MAX_MEMORY_SIZE - 1, fits.sections().get(1).address());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> pass.prepare(List.of(main, sub), Memory.MAX_MEMORY_SIZE - 2))
                .getMessage().contains("ERR_MEMORY_OVERFLOW"));
        assertThrows(IllegalArgumentException.class, () -> pass.prepare(List.of(main), -1));
        assertThrows(IllegalArgumentException.class, () -> pass.prepare(List.of(invalidDefinition), 0));
        assertThrows(IllegalArgumentException.class, () -> pass.prepare(List.of(), 0));
    }
}
