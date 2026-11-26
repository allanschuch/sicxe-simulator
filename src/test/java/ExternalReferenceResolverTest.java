import java.util.List;
import java.util.OptionalInt;
import loader.ExternalReferenceResolver;
import loader.LinkerPassOne;
import loader.ObjectProgramReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExternalReferenceResolverTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final ExternalReferenceResolver resolver = new ExternalReferenceResolver();

    @Test
    void resolvesForwardAndBackwardReferencesAndPreservesOperations() {
        var main = reader.readModule("HMAIN  000000000010\nDFIRST 000000\nRLATER \n"
                + "M00000105+LATER\nM00000406-FIRST\nM00000705\nE\n");
        var sub = reader.readModule("HSUB   000000000010\nDLATER 000005\nRFIRST \n"
                + "M00000105+FIRST\nM00000406-SUB\nE\n");
        var firstPass = new LinkerPassOne().prepare(List.of(main, sub), 0);

        var sections = resolver.resolve(firstPass);
        var mainChanges = sections.get(0).modifications();
        assertEquals(OptionalInt.of(0x15), mainChanges.get(0).symbolValue());
        assertEquals(ObjectProgramReader.Operation.ADD, mainChanges.get(0).modification().adjustment().orElseThrow()
                .operation());
        assertEquals(OptionalInt.of(0), mainChanges.get(1).symbolValue());
        assertEquals(ObjectProgramReader.Operation.SUBTRACT, mainChanges.get(1).modification().adjustment()
                .orElseThrow().operation());
        assertEquals(OptionalInt.empty(), mainChanges.get(2).symbolValue());
        assertEquals(OptionalInt.of(0), sections.get(1).modifications().get(0).symbolValue());
        assertEquals(OptionalInt.of(0x10), sections.get(1).modifications().get(1).symbolValue());
    }

    @Test
    void reportsUndefinedSymbolsFromReferencesAndModifications() {
        var missingReference = reader.readModule("HMAIN  000000000010\nRLOST  \nE\n");
        var missingModification = reader.readModule("HMAIN  000000000010\nM00000105+LOST\nE\n");
        for (var module : List.of(missingReference, missingModification)) {
            var firstPass = new LinkerPassOne().prepare(List.of(module), 0x4000);
            var error = assertThrows(IllegalArgumentException.class, () -> resolver.resolve(firstPass));
            assertTrue(error.getMessage().contains("ERR_UNDEFINED_SYMBOL"));
            assertTrue(error.getMessage().contains("LOST"));
            assertTrue(error.getMessage().contains("MAIN"));
        }
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(null));
    }
}
