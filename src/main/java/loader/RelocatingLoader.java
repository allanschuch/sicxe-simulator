package loader;

import model.machine.SICXEMachine;

/** Finaliza a relocação e carrega um objeto SIC/XE previamente ligado. */
public final class RelocatingLoader {
    public int load(String linkedObject, SICXEMachine machine, int loadAddress) {
        if (machine == null) {
            throw new IllegalArgumentException("Máquina ausente.");
        }
        ObjectProgramReader.Module module = new ObjectProgramReader().readModule(linkedObject);
        LinkingLoaderEngine engine = new LinkingLoaderEngine();
        LinkingLoaderEngine.PreparedProgram prepared = engine.prepare(
                java.util.List.of(new LinkingLoaderEngine.Input(
                        module, SectionImageBuilder.TextAddressMode.SECTION_RELATIVE)),
                loadAddress);
        return new AbsoluteLoader().load(prepared, machine);
    }
}
