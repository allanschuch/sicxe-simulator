import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import loader.LinkerPassOne;
import loader.ObjectProgramReader;
import loader.SectionImageBuilder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SectionImageBuilderTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final SectionImageBuilder builder = new SectionImageBuilder();

    @Test
    void buildsExistingObjectUsingAssemblyOriginAndPreservesGaps() throws Exception {
        var module = reader.readModule(Files.readString(Path.of("test-programs", "addressing.obj")));
        var section = new LinkerPassOne().prepare(List.of(module), 0x5000).sections().get(0);

        var image = builder.build(section, SectionImageBuilder.TextAddressMode.ASSEMBLY_ADDRESS);
        assertEquals(0x5000, image.getLoadAddress());
        assertEquals(0x1025, image.getBytes().length);
        assertEquals(0x69, image.getBytes()[0] & 0xFF);
        assertTrue(image.isInitialized(0x1e));
        assertFalse(image.isInitialized(0x1f));
        assertTrue(image.isInitialized(0x1022));
        assertEquals(1, image.getBytes()[0x1024]);
        byte[] copy = image.getBytes();
        copy[0] = 0;
        assertEquals(0x69, image.getBytes()[0] & 0xFF);
    }

    @Test
    void supportsExplicitRelativeAddressesWithNonzeroHeaderOrigin() {
        var module = reader.readModule("HMAIN  001000000006\nT00000102aabb\nE\n");
        var section = new LinkerPassOne().prepare(List.of(module), 0x4000).sections().get(0);
        var image = builder.build(section, SectionImageBuilder.TextAddressMode.SECTION_RELATIVE);

        assertArrayEquals(new byte[] { 0, (byte) 0xaa, (byte) 0xbb, 0, 0, 0 }, image.getBytes());
        assertFalse(image.isInitialized(0));
        assertTrue(image.isInitialized(1));
        assertThrows(IllegalArgumentException.class,
                () -> builder.build(section, SectionImageBuilder.TextAddressMode.ASSEMBLY_ADDRESS));
    }

    @Test
    void rejectsTextOutsideSectionAndOverlappingRecords() {
        for (String texts : List.of("T000003020102\n", "T000001020102\nT0000020103\n")) {
            var module = reader.readModule("HMAIN  000000000004\n" + texts + "E\n");
            var section = new LinkerPassOne().prepare(List.of(module), 0).sections().get(0);
            var error = assertThrows(IllegalArgumentException.class,
                    () -> builder.build(section, SectionImageBuilder.TextAddressMode.SECTION_RELATIVE));
            assertTrue(error.getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
    }
}
