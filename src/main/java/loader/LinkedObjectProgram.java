package loader;

import assembler.ListingLine;
import assembler.ObjectProgram;
import java.util.List;

/** Objeto SIC/XE combinado, ligado e ainda relocável no momento da carga. */
public final class LinkedObjectProgram {
    public static final String DEFAULT_NAME = "LINKED";

    private final String name;
    private final int length;
    private final List<ObjectProgramReader.Definition> definitions;
    private final List<String> references;
    private final List<ObjectProgram.TextRecord> texts;
    private final List<ObjectProgramReader.Modification> modifications;
    private final int entryPoint;

    public LinkedObjectProgram(String name, int length, List<ObjectProgramReader.Definition> definitions,
            List<String> references, List<ObjectProgram.TextRecord> texts,
            List<ObjectProgramReader.Modification> modifications, int entryPoint) {
        ExternalSymbolTable.validateName(name);
        if (length <= 0 || entryPoint < 0 || entryPoint >= length) {
            throw new IllegalArgumentException("Objeto ligado deve ter tamanho e entrada válidos.");
        }
        this.name = name;
        this.length = length;
        this.definitions = List.copyOf(definitions);
        this.references = List.copyOf(references);
        this.texts = texts.stream()
                .map(text -> new ObjectProgram.TextRecord(text.getAddress(), text.getBytes()))
                .toList();
        this.modifications = List.copyOf(modifications);
        this.entryPoint = entryPoint;
    }

    public String getName() { return name; }

    public int getLength() { return length; }

    public List<ObjectProgramReader.Definition> getDefinitions() { return definitions; }

    public List<String> getReferences() { return references; }

    public List<ObjectProgram.TextRecord> getTextRecords() {
        return texts.stream().map(text -> new ObjectProgram.TextRecord(text.getAddress(), text.getBytes())).toList();
    }

    public List<ObjectProgramReader.Modification> getModifications() { return modifications; }

    public int getEntryPoint() { return entryPoint; }

    /** Serializa no formato SIC/XE H/D/R/T/M/E aceito pelo leitor do projeto. */
    public String serialize() {
        StringBuilder out = new StringBuilder(String.format("H%-6s%06X%06X%n", name, 0, length));
        for (ObjectProgramReader.Definition definition : definitions) {
            out.append(String.format("D%-6s%06X%n", definition.name(), definition.address()));
        }
        for (String reference : references) {
            out.append(String.format("R%-6s%n", reference));
        }
        for (ObjectProgram.TextRecord text : texts) {
            byte[] bytes = text.getBytes();
            out.append(String.format("T%06X%02X%s%n", text.getAddress(), bytes.length, ListingLine.hex(bytes)));
        }
        for (ObjectProgramReader.Modification modification : modifications) {
            out.append(String.format("M%06X%02X", modification.address(), modification.halfBytes()));
            if (modification.adjustment().isPresent()) {
                ObjectProgramReader.SymbolAdjustment adjustment = modification.adjustment().orElseThrow();
                char sign = adjustment.operation() == ObjectProgramReader.Operation.ADD ? '+' : '-';
                out.append(sign).append(String.format("%-6s", adjustment.symbol()));
            }
            out.append(System.lineSeparator());
        }
        return out.append(String.format("E%06X%n", entryPoint)).toString();
    }
}
