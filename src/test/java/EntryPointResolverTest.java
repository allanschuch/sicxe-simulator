import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import loader.EntryPointResolver;
import loader.LinkerPassOne;
import loader.ObjectProgramReader;
import loader.SectionImageBuilder.TextAddressMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EntryPointResolverTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final EntryPointResolver resolver = new EntryPointResolver();

    @Test
    void relocatesExistingObjectEntryUsingAssemblyOrigin() throws Exception {
        var module = reader.readModule(Files.readString(Path.of("test-programs", "addressing.obj")));
        var firstPass = new LinkerPassOne().prepare(List.of(module), 0x5000);
        assertEquals(0x5000, resolver.resolve(firstPass, List.of(TextAddressMode.ASSEMBLY_ADDRESS)));
    }

    @Test
    void defaultsToProgramAddressAndUsesLastExplicitEntry() {
        var main = reader.readModule("HMAIN  001000000010\nE\n");
        var sub = reader.readModule("HSUB   000000000010\nE\n");
        var pass = new LinkerPassOne();
        var modes = List.of(TextAddressMode.ASSEMBLY_ADDRESS, TextAddressMode.SECTION_RELATIVE);
        assertEquals(0x4000, resolver.resolve(pass.prepare(List.of(main, sub), 0x4000), modes));

        main = reader.readModule("HMAIN  001000000010\nE001003\n");
        sub = reader.readModule("HSUB   000000000010\nE000005\n");
        assertEquals(0x4015, resolver.resolve(pass.prepare(List.of(main, sub), 0x4000), modes));
        sub = reader.readModule("HSUB   000000000010\nE000000\n");
        assertEquals(0x4010, resolver.resolve(pass.prepare(List.of(main, sub), 0x4000), modes));
    }

    @Test
    void rejectsEntriesOutsideTheirSectionAndMissingModes() {
        for (String end : List.of("E000010", "E000011")) {
            var module = reader.readModule("HMAIN  000000000010\n" + end + "\n");
            var firstPass = new LinkerPassOne().prepare(List.of(module), 0x100);
            assertTrue(assertThrows(IllegalArgumentException.class,
                    () -> resolver.resolve(firstPass, List.of(TextAddressMode.SECTION_RELATIVE)))
                    .getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        var module = reader.readModule("HMAIN  001000000010\nE000FFF\n");
        var firstPass = new LinkerPassOne().prepare(List.of(module), 0x100);
        assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve(firstPass, List.of(TextAddressMode.ASSEMBLY_ADDRESS)));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(firstPass, List.of()));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(firstPass, Arrays.asList((TextAddressMode) null)));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(null, List.of()));
    }
}
