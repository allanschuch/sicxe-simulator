import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import controller.MachineController;
import controller.MachineStateListener;
import loader.LinkingLoaderEngine;
import loader.RelocatingLoader;
import loader.ObjectProgramReader;
import loader.SectionImageBuilder.TextAddressMode;
import model.machine.SICXEMachine;
import model.types.Register;
import model.types.Word24;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LinkingLoaderEngineTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();
    private final LinkingLoaderEngine engine = new LinkingLoaderEngine();

    @Test
    void preparesTwoLinkedModulesWithForwardReference() {
        var main = reader.readModule("HMAIN  000000000006\nRSUB   \n"
                + "T00000006031000000000\nM00000105+SUB\nE000000\n");
        var sub = reader.readModule("HSUB   000000000003\nT0000000300002A\nE\n");

        var result = engine.prepare(List.of(
                new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(sub, TextAddressMode.SECTION_RELATIVE)), 0x4000);
        assertEquals(0x4000, result.entryPoint());
        assertEquals(0x4000, result.images().get(0).getLoadAddress());
        assertEquals(0x4006, result.images().get(1).getLoadAddress());
        assertArrayEquals(new byte[] { 3, 0x10, 0x40, 0x06, 0, 0 }, result.images().get(0).getBytes());
        assertArrayEquals(new byte[] { 0, 0, 42 }, result.images().get(1).getBytes());
    }

    @Test
    void preparesExistingObjectWithNonzeroAssemblyOrigin() throws Exception {
        var module = reader.readModule(Files.readString(Path.of("test-programs", "addressing.obj")));
        var result = engine.prepare(List.of(new LinkingLoaderEngine.Input(module, TextAddressMode.ASSEMBLY_ADDRESS)),
                0x5000);
        assertEquals(0x5000, result.entryPoint());
        byte[] image = result.images().get(0).getBytes();
        assertArrayEquals(new byte[] { 0x69, 0x10, 0x60, 0x22 }, java.util.Arrays.copyOf(image, 4));
    }

    @Test
    void manualLinkedObjectSamplesResolveAndRejectAsDocumented() throws Exception {
        var main = reader.readModule(Files.readString(Path.of("test-programs", "linker-main.obj")));
        var data = reader.readModule(Files.readString(Path.of("test-programs", "linker-data.obj")));
        var result = engine.prepare(List.of(
                new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(data, TextAddressMode.SECTION_RELATIVE)), 0x4000);
        assertArrayEquals(new byte[] { 3, 0x10, 0x40, 0x07, 0x4F, 0, 0 },
                result.images().get(0).getBytes());
        var machine = new SICXEMachine();
        engine.load(List.of(new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(data, TextAddressMode.SECTION_RELATIVE)), machine, 0x4000);
        machine.step();
        assertEquals(42, machine.getRegisters().get(Register.A).toIntUnsigned());

        var undefined = reader.readModule(Files.readString(Path.of("test-programs", "linker-undefined.obj")));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> engine.prepare(List.of(
                new LinkingLoaderEngine.Input(undefined, TextAddressMode.SECTION_RELATIVE)), 0x4000))
                .getMessage().contains("ERR_UNDEFINED_SYMBOL"));
    }

    @Test
    void linkerOnlyProducesRelocatableObjectLoadableAtDifferentAddresses() {
        var main = reader.readModule("HMAIN  000000000007\nRVALUE \n"
                + "T00000007031000004F0000\nM00000105+VALUE\nE000000\n");
        var data = reader.readModule("HDATA  000000000003\nDVALUE 000000\n"
                + "T0000000300002A\nE\n");
        var inputs = List.of(new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(data, TextAddressMode.SECTION_RELATIVE));
        var linked = engine.linkOnly(inputs);
        String object = linked.serialize();
        var linkedModule = reader.readModule(object);
        assertEquals(0, linkedModule.header().startAddress());
        assertEquals(10, linkedModule.header().length());
        assertEquals(List.of(new ObjectProgramReader.Definition("VALUE", 7)), linkedModule.definitions());
        assertEquals(List.of("LINKED"), linkedModule.references());
        assertEquals(1, linkedModule.modifications().get(0).address());
        assertEquals("LINKED", linkedModule.modifications().get(0).adjustment().orElseThrow().symbol());

        for (int loadAddress : List.of(0x4000, 0x5000)) {
            var machine = new SICXEMachine();
            assertEquals(loadAddress, new RelocatingLoader().load(object, machine, loadAddress));
            assertArrayEquals(new int[] { 0x03, 0x10, (loadAddress + 7) >> 8 & 0xFF,
                    loadAddress + 7 & 0xFF },
                    new int[] { machine.getMemory().readByte(loadAddress),
                            machine.getMemory().readByte(loadAddress + 1),
                            machine.getMemory().readByte(loadAddress + 2),
                            machine.getMemory().readByte(loadAddress + 3) });
            machine.step();
            assertEquals(42, machine.getRegisters().get(Register.A).toIntUnsigned());
            assertEquals(42, machine.getMemory().readWord(loadAddress + 7).toIntUnsigned());
        }
    }

    @Test
    void linkerOnlyNormalizesExistingImplicitRelocationsBeforeDeferringThem() throws Exception {
        var module = reader.readModule(Files.readString(Path.of("test-programs", "addressing.obj")));
        String linked = engine.linkOnly(List.of(
                new LinkingLoaderEngine.Input(module, TextAddressMode.ASSEMBLY_ADDRESS))).serialize();
        var machine = new SICXEMachine();
        new RelocatingLoader().load(linked, machine, 0x5000);
        assertArrayEquals(new int[] { 0x69, 0x10, 0x60, 0x22 },
                new int[] { machine.getMemory().readByte(0x5000), machine.getMemory().readByte(0x5001),
                        machine.getMemory().readByte(0x5002), machine.getMemory().readByte(0x5003) });
    }

    @Test
    void rejectsUndefinedSymbolsInvalidModificationsAndUninitializedEntry() {
        for (String source : List.of(
                "HMAIN  000000000003\nRLOST  \nT00000003000000\nE000000\n",
                "HMAIN  000000000003\nT00000003000000\nM00000205+MAIN\nE000000\n",
                "HMAIN  000000000003\nT0000010100\nE000000\n")) {
            var input = new LinkingLoaderEngine.Input(reader.readModule(source), TextAddressMode.SECTION_RELATIVE);
            assertThrows(IllegalArgumentException.class, () -> engine.prepare(List.of(input), 0x4000), source);
        }
    }

    @Test
    void loadsAndExecutesInstructionReferencingAnotherModule() {
        var main = reader.readModule("HMAIN  000000000006\nRSUB   \n"
                + "T00000006031000000000\nM00000105+SUB\nE000000\n");
        var sub = reader.readModule("HSUB   000000000003\nT0000000300002A\nE\n");
        var inputs = List.of(new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(sub, TextAddressMode.SECTION_RELATIVE));
        var vm = new SICXEMachine();
        vm.getMemory().writeByte(0, 99);

        assertEquals(0x4000, engine.load(inputs, vm, 0x4000));
        assertEquals(0, vm.getMemory().readByte(0));
        assertEquals(0x4000, vm.getRegisters().getPC());
        assertEquals(42, vm.getMemory().readWord(0x4006).toIntUnsigned());
        vm.step();
        assertEquals(42, vm.getRegisters().get(Register.A).toIntUnsigned());
    }

    @Test
    void failedLoadPreservesMemoryAndRegisters() {
        var invalid = reader.readModule("HMAIN  000000000003\nRLOST  \n"
                + "T00000003000000\nE000000\n");
        var inputs = List.of(new LinkingLoaderEngine.Input(invalid, TextAddressMode.SECTION_RELATIVE));
        var vm = new SICXEMachine();
        vm.getMemory().writeByte(0, 99);
        vm.getRegisters().setPC(0x1234);
        vm.getRegisters().set(Register.A, new Word24(42));

        assertThrows(IllegalArgumentException.class, () -> engine.load(inputs, vm, 0x4000));
        assertEquals(99, vm.getMemory().readByte(0));
        assertEquals(0x1234, vm.getRegisters().getPC());
        assertEquals(42, vm.getRegisters().get(Register.A).toIntUnsigned());
        assertThrows(IllegalArgumentException.class, () -> engine.load(inputs, null, 0x4000));
    }

    @Test
    void controllerLoadsLinkedModulesAndRestoresEntryOnReset() {
        var main = reader.readModule("HMAIN  000000000006\nRSUB   \n"
                + "T00000006031000000000\nM00000105+SUB\nE000000\n");
        var sub = reader.readModule("HSUB   000000000003\nT0000000300002A\nE\n");
        var inputs = List.of(new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(sub, TextAddressMode.SECTION_RELATIVE));
        var vm = new SICXEMachine();
        var controller = new MachineController(vm);

        assertTrue(controller.loadLinkedPrograms(inputs, 0x4000));
        controller.step();
        assertEquals(42, vm.getRegisters().get(Register.A).toIntUnsigned());
        controller.reset();
        assertEquals(0x4000, controller.getEntryPoint());
        assertEquals(0x4000, vm.getRegisters().getPC());
        assertEquals(42, vm.getMemory().readWord(0x4006).toIntUnsigned());
        assertEquals(0, vm.getRegisters().get(Register.A).toIntUnsigned());
    }

    @Test
    void controllerReportsFailureAndKeepsPreviousProgram() {
        var valid = reader.readModule("HMAIN  000000000003\nT00000003010007\nE000000\n");
        var invalid = reader.readModule("HBAD   000000000003\nRLOST  \nT00000003000000\nE000000\n");
        var vm = new SICXEMachine();
        var controller = new MachineController(vm);
        String[] error = { null };
        controller.setMachineStateListener(new MachineStateListener() {
            public void onMachineStateChanged() { }
            public void onMachineError(String message) { error[0] = message; }
        });
        assertTrue(controller.loadLinkedPrograms(
                List.of(new LinkingLoaderEngine.Input(valid, TextAddressMode.SECTION_RELATIVE)), 0x4000));

        assertFalse(controller.loadLinkedPrograms(
                List.of(new LinkingLoaderEngine.Input(invalid, TextAddressMode.SECTION_RELATIVE)), 0x5000));
        assertNotNull(error[0]);
        assertTrue(error[0].contains("ERR_UNDEFINED_SYMBOL"));
        assertEquals(0x4000, controller.getEntryPoint());
        assertEquals(0x4000, vm.getRegisters().getPC());
        assertEquals(1, vm.getMemory().readByte(0x4000));
    }

    @Test
    void controllerLoadsRelocatableLinkedObjectAndRestoresEntryOnReset() {
        var main = reader.readModule("HMAIN  000000000007\nRVALUE \n"
                + "T00000007031000004F0000\nM00000105+VALUE\nE000000\n");
        var data = reader.readModule("HDATA  000000000003\nDVALUE 000000\n"
                + "T0000000300002A\nE\n");
        var linked = engine.linkOnly(List.of(new LinkingLoaderEngine.Input(main, TextAddressMode.SECTION_RELATIVE),
                new LinkingLoaderEngine.Input(data, TextAddressMode.SECTION_RELATIVE))).serialize();
        var machine = new SICXEMachine();
        var controller = new MachineController(machine);

        assertTrue(controller.loadRelocatableObject(linked, 0x5000));
        assertEquals(0x5000, controller.getEntryPoint());
        controller.step();
        assertEquals(42, machine.getRegisters().get(Register.A).toIntUnsigned());
        controller.reset();
        assertEquals(0x5000, machine.getRegisters().getPC());
    }
}
