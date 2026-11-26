package loader;

import assembler.ObjectProgram;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import model.machine.SICXEMachine;

/** Coordena a ligação e a carga de módulos na máquina SIC/XE. */
public final class LinkingLoaderEngine {
    public record Input(ObjectProgramReader.Module module, SectionImageBuilder.TextAddressMode addressMode) { }

    public record PreparedProgram(int entryPoint, List<SectionImageBuilder.Image> images) {
        public PreparedProgram {
            images = List.copyOf(images);
        }
    }

    /**
     * Aloca seções, resolve símbolos, prepara imagens e calcula a entrada.
     * Nenhuma imagem é retornada se qualquer etapa falhar.
     */
    public PreparedProgram prepare(List<Input> inputs, int programAddress) {
        if (inputs == null || inputs.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos um módulo objeto.");
        }
        List<ObjectProgramReader.Module> modules = new ArrayList<>();
        List<SectionImageBuilder.TextAddressMode> modes = new ArrayList<>();
        for (Input input : inputs) {
            if (input == null || input.module() == null || input.addressMode() == null) {
                throw new IllegalArgumentException("Cada módulo exige um modo de endereçamento.");
            }
            modules.add(input.module());
            modes.add(input.addressMode());
        }

        LinkerPassOne.Result firstPass = new LinkerPassOne().prepare(modules, programAddress);
        List<ExternalReferenceResolver.ResolvedSection> resolved =
                new ExternalReferenceResolver().resolve(firstPass);
        int entry = new EntryPointResolver().resolve(firstPass, modes);
        SectionImageBuilder builder = new SectionImageBuilder();
        ModificationApplier applier = new ModificationApplier();
        List<SectionImageBuilder.Image> images = new ArrayList<>();
        boolean entryInitialized = false;
        for (int i = 0; i < firstPass.sections().size(); i++) {
            LinkerPassOne.Section section = firstPass.sections().get(i);
            SectionImageBuilder.Image image = applier.apply(builder.build(section, modes.get(i)), resolved.get(i));
            int entryOffset = entry - section.address();
            if (entryOffset >= 0 && entryOffset < section.module().header().length()) {
                entryInitialized = image.isInitialized(entryOffset);
            }
            images.add(image);
        }
        if (!entryInitialized) {
            throw new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: entrada não aponta para bytes inicializados.");
        }
        return new PreparedProgram(entry, images);
    }

    /**
     * Liga módulos sem fixar o endereço final. O resultado contém offsets relativos
     * e registros M que o carregador relocador concluirá posteriormente.
     */
    public LinkedObjectProgram linkOnly(List<Input> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos um módulo objeto.");
        }
        List<ObjectProgramReader.Module> modules = new ArrayList<>();
        List<SectionImageBuilder.TextAddressMode> modes = new ArrayList<>();
        for (Input input : inputs) {
            if (input == null || input.module() == null || input.addressMode() == null) {
                throw new IllegalArgumentException("Cada módulo exige um modo de endereçamento.");
            }
            modules.add(input.module());
            modes.add(input.addressMode());
        }

        LinkerPassOne.Result firstPass = new LinkerPassOne().prepare(modules, 0);
        List<ExternalReferenceResolver.ResolvedSection> resolved =
                new ExternalReferenceResolver().resolve(firstPass);
        int entry = new EntryPointResolver().resolve(firstPass, modes);
        String linkedName = uniqueLinkedName(firstPass.symbols());
        SectionImageBuilder builder = new SectionImageBuilder();
        ModificationApplier applier = new ModificationApplier();
        List<ObjectProgram.TextRecord> texts = new ArrayList<>();
        List<ObjectProgramReader.Modification> modifications = new ArrayList<>();
        List<ObjectProgramReader.Definition> definitions = new ArrayList<>();
        int length = 0;
        boolean entryInitialized = false;

        for (int i = 0; i < firstPass.sections().size(); i++) {
            LinkerPassOne.Section section = firstPass.sections().get(i);
            ExternalReferenceResolver.ResolvedSection resolvedSection = resolved.get(i);
            SectionImageBuilder.Image image = applier.apply(builder.build(section, modes.get(i)), resolvedSection);
            int sectionEnd = section.address() + section.module().header().length();
            length = Math.max(length, sectionEnd);
            int entryOffset = entry - section.address();
            if (entryOffset >= 0 && entryOffset < section.module().header().length()) {
                entryInitialized = image.isInitialized(entryOffset);
            }
            appendTextRecords(texts, image, section.address());
            for (ObjectProgramReader.Definition definition : section.module().definitions()) {
                int value = firstPass.symbols().find(definition.name()).orElseThrow().value();
                definitions.add(new ObjectProgramReader.Definition(definition.name(), value));
            }
            for (ExternalReferenceResolver.ResolvedModification modification : resolvedSection.modifications()) {
                ObjectProgramReader.Operation operation = modification.modification().adjustment()
                        .map(ObjectProgramReader.SymbolAdjustment::operation)
                        .orElse(ObjectProgramReader.Operation.ADD);
                modifications.add(new ObjectProgramReader.Modification(
                        section.address() + modification.modification().address(),
                        modification.modification().halfBytes(),
                        java.util.Optional.of(new ObjectProgramReader.SymbolAdjustment(operation, linkedName))));
            }
        }
        if (length <= 0 || !entryInitialized) {
            throw new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: entrada não aponta para bytes inicializados.");
        }
        List<String> references = modifications.isEmpty() ? List.of() : List.of(linkedName);
        return new LinkedObjectProgram(linkedName, length, definitions, references, texts, modifications, entry);
    }

    private static String uniqueLinkedName(ExternalSymbolTable symbols) {
        if (symbols.find(LinkedObjectProgram.DEFAULT_NAME).isEmpty()) {
            return LinkedObjectProgram.DEFAULT_NAME;
        }
        for (int i = 0; i < 36 * 36 * 36; i++) {
            String candidate = "LNK" + Integer.toString(i, 36).toUpperCase(java.util.Locale.ROOT);
            if (symbols.find(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalArgumentException("Não foi possível escolher o nome da seção ligada.");
    }

    private static void appendTextRecords(List<ObjectProgram.TextRecord> target,
            SectionImageBuilder.Image image, int sectionOffset) {
        byte[] bytes = image.getBytes();
        int offset = 0;
        while (offset < bytes.length) {
            while (offset < bytes.length && !image.isInitialized(offset)) {
                offset++;
            }
            if (offset == bytes.length) {
                break;
            }
            int start = offset;
            while (offset < bytes.length && image.isInitialized(offset) && offset - start < 30) {
                offset++;
            }
            target.add(new ObjectProgram.TextRecord(sectionOffset + start, Arrays.copyOfRange(bytes, start, offset)));
        }
    }

    /**
     * Executa o modo ligador-relocador: finaliza os endereços no endereço solicitado
     * e entrega a imagem absoluta ao carregador absoluto.
     */
    public int load(List<Input> inputs, SICXEMachine machine, int programAddress) {
        if (machine == null) {
            throw new IllegalArgumentException("Máquina ausente.");
        }
        return new AbsoluteLoader().load(prepare(inputs, programAddress), machine);
    }
}
