package view;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import controller.MachineController;
import loader.SectionImageBuilder.TextAddressMode;
import model.machine.SICXEMachine;
import model.types.Register;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class LinkedObjectFilesTest {
    @TempDir
    Path directory;

    @Test
    void readsFilesInSelectedOrderWithTheirAddressModes() throws Exception {
        Path main = directory.resolve("main.obj");
        Path sub = directory.resolve("sub.obj");
        Files.writeString(main, "HMAIN  000000000001\nT0000000100\nE000000\n");
        Files.writeString(sub, "HSUB   001000000001\nT0010000100\nE\n");

        var inputs = AssemblerPanel.readLinkedObjects(List.of(main, sub),
                List.of(TextAddressMode.SECTION_RELATIVE, TextAddressMode.ASSEMBLY_ADDRESS));
        assertEquals("MAIN", inputs.get(0).module().header().name());
        assertEquals("SUB", inputs.get(1).module().header().name());
        assertEquals(TextAddressMode.SECTION_RELATIVE, inputs.get(0).addressMode());
        assertEquals(TextAddressMode.ASSEMBLY_ADDRESS, inputs.get(1).addressMode());
    }

    @Test
    void identifiesInvalidFileAndLine() throws Exception {
        Path bad = directory.resolve("bad.obj");
        Files.writeString(bad, "HMAIN  000000000001\nT00000001ZZ\nE\n");
        var error = assertThrows(IllegalArgumentException.class, () -> AssemblerPanel.readLinkedObjects(
                List.of(bad), List.of(TextAddressMode.SECTION_RELATIVE)));
        assertTrue(error.getMessage().contains("bad.obj"));
        assertTrue(error.getMessage().contains("linha 2"));
    }

    @Test
    void selectedFilesCanBeLinkedAndExecutedThroughController() throws Exception {
        Path main = directory.resolve("main.obj");
        Path sub = directory.resolve("sub.obj");
        Files.writeString(main, "HMAIN  000000000006\nRSUB   \n"
                + "T00000006031000000000\nM00000105+SUB\nE000000\n");
        Files.writeString(sub, "HSUB   000000000003\nT0000000300002A\nE\n");
        var inputs = AssemblerPanel.readLinkedObjects(List.of(main, sub),
                List.of(TextAddressMode.SECTION_RELATIVE, TextAddressMode.SECTION_RELATIVE));
        var machine = new SICXEMachine();
        var controller = new MachineController(machine);

        assertTrue(controller.loadLinkedPrograms(inputs, 0x4000));
        controller.step();
        assertEquals(42, machine.getRegisters().get(Register.A).toIntUnsigned());
    }
}
