import assembler.ObjectProgram;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import loader.ExternalReferenceResolver;
import loader.LinkerPassOne;
import loader.ModificationApplier;
import loader.ObjectLoader;
import loader.ObjectProgramReader;
import loader.SectionImageBuilder;
import model.machine.SICXEMachine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModificationApplierTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final SectionImageBuilder builder = new SectionImageBuilder();
    private final ModificationApplier applier = new ModificationApplier();

    @Test
    void appliesExternalAdditionsAndSubtractionsWithoutChangingOriginalImage() {
        var main = reader.readModule("HMAIN  000000000006\n"
                + "T00000006A00000000000\nM00000005+SUB\nM00000306-SUB\nE\n");
        var sub = reader.readModule("HSUB   000000000001\nE\n");
        var firstPass = new LinkerPassOne().prepare(List.of(main, sub), 0x100);
        var resolved = new ExternalReferenceResolver().resolve(firstPass).get(0);
        var image = builder.build(firstPass.sections().get(0), SectionImageBuilder.TextAddressMode.SECTION_RELATIVE);

        var adjusted = applier.apply(image, resolved);
        assertArrayEquals(new byte[] { (byte) 0xA0, 0x01, 0x06, (byte) 0xFF, (byte) 0xFE, (byte) 0xFA },
                adjusted.getBytes());
        assertArrayEquals(new byte[] { (byte) 0xA0, 0, 0, 0, 0, 0 }, image.getBytes());
    }

    @Test
    void implicitRelocationMatchesExistingLoaderForRealObject() throws Exception {
        String source = Files.readString(Path.of("test-programs", "addressing.obj"));
        var module = reader.readModule(source);
        var firstPass = new LinkerPassOne().prepare(List.of(module), 0x5000);
        var image = builder.build(firstPass.sections().get(0), SectionImageBuilder.TextAddressMode.ASSEMBLY_ADDRESS);
        var resolved = new ExternalReferenceResolver().resolve(firstPass).get(0);
        byte[] adjusted = applier.apply(image, resolved).getBytes();

        var vm = new SICXEMachine();
        new ObjectLoader().load(ObjectProgram.parse(source), vm, 0x5000);
        for (int i = 0; i < adjusted.length; i++) {
            assertEquals(vm.getMemory().readByte(0x5000 + i), adjusted[i] & 0xFF, "offset " + i);
        }
    }

    @Test
    void appliesMultipleModificationsToTheSameFieldInOrder() {
        var main = reader.readModule("HMAIN  000000000003\nT00000003000000\n"
                + "M00000006+SUB\nM00000006-MAIN\nE\n");
        var sub = reader.readModule("HSUB   000000000001\nE\n");
        var firstPass = new LinkerPassOne().prepare(List.of(main, sub), 0x100);
        var image = builder.build(firstPass.sections().get(0), SectionImageBuilder.TextAddressMode.SECTION_RELATIVE);
        var resolved = new ExternalReferenceResolver().resolve(firstPass).get(0);
        assertArrayEquals(new byte[] { 0, 0, 3 }, applier.apply(image, resolved).getBytes());
    }

    @Test
    void rejectsImplicitRelocationOverflowWithoutChangingImage() {
        var module = reader.readModule("HMAIN  000000000004\nT00000004031FFFFF\nM00000105\nE\n");
        var firstPass = new LinkerPassOne().prepare(List.of(module), 1);
        var image = builder.build(firstPass.sections().get(0), SectionImageBuilder.TextAddressMode.SECTION_RELATIVE);
        var resolved = new ExternalReferenceResolver().resolve(firstPass).get(0);
        assertThrows(IllegalArgumentException.class, () -> applier.apply(image, resolved));
        assertArrayEquals(new byte[] { 3, 0x1F, (byte) 0xFF, (byte) 0xFF }, image.getBytes());
    }

    @Test
    void rejectsUninitializedOrOutOfRangeFieldsWithoutChangingImage() {
        for (String modification : List.of("M00000106+MAIN", "M00000406+MAIN", "M00000007+MAIN")) {
            var module = reader.readModule("HMAIN  000000000005\nT000000020102\n" + modification + "\nE\n");
            var firstPass = new LinkerPassOne().prepare(List.of(module), 0);
            var image = builder.build(firstPass.sections().get(0), SectionImageBuilder.TextAddressMode.SECTION_RELATIVE);
            var resolved = new ExternalReferenceResolver().resolve(firstPass).get(0);
            assertThrows(IllegalArgumentException.class, () -> applier.apply(image, resolved));
            assertArrayEquals(new byte[] { 1, 2, 0, 0, 0 }, image.getBytes());
        }
    }
}
