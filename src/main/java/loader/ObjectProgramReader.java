package loader;

import assembler.ObjectProgram;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Leitor de registros e de um módulo objeto SIC/XE com uma seção de controle.
 */
public final class ObjectProgramReader {
    public record Header(String name, int startAddress, int length) { }

    public record Definition(String name, int address) { }

    public enum Operation { ADD, SUBTRACT }

    public record SymbolAdjustment(Operation operation, String symbol) { }

    public record Modification(int address, int halfBytes, Optional<SymbolAdjustment> adjustment) { }

    public record Module(Header header, List<Definition> definitions, List<String> references,
            List<ObjectProgram.TextRecord> texts, List<Modification> modifications, OptionalInt entryPoint) {
        public Module {
            definitions = List.copyOf(definitions);
            references = List.copyOf(references);
            texts = List.copyOf(texts);
            modifications = List.copyOf(modifications);
        }
    }

    /**
     * Lê um módulo com uma seção, verificando a ordem e a sintaxe dos registros.
     * Endereços e referências ainda não são validados em relação à seção ou à ESTAB.
     */
    public Module readModule(String source) {
        if (source == null) {
            throw invalid("Módulo ausente.");
        }
        Header header = null;
        List<Definition> definitions = new ArrayList<>();
        List<String> references = new ArrayList<>();
        List<ObjectProgram.TextRecord> texts = new ArrayList<>();
        List<Modification> modifications = new ArrayList<>();
        OptionalInt entryPoint = OptionalInt.empty();
        boolean ended = false;
        boolean sawText = false;
        boolean sawModification = false;
        int number = 0;
        for (String raw : source.split("\\R")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            String line = raw.stripLeading();
            try {
                if (ended) {
                    throw invalid("Há registros após E.");
                }
                char type = line.charAt(0);
                if (header == null && type != 'H') {
                    throw invalid("O primeiro registro deve ser H.");
                }
                switch (type) {
                    case 'H' -> {
                        if (header != null) {
                            throw invalid("Cabeçalho H repetido.");
                        }
                        header = readHeader(line);
                    }
                    case 'D', 'R' -> {
                        if (sawText || sawModification) {
                            throw invalid("Registros D e R devem preceder T e M.");
                        }
                        if (type == 'D') {
                            definitions.addAll(readDefinitions(line));
                        } else {
                            references.addAll(readReferences(line));
                        }
                    }
                    case 'T' -> {
                        if (sawModification) {
                            throw invalid("Registro T após M.");
                        }
                        texts.add(readText(line));
                        sawText = true;
                    }
                    case 'M' -> {
                        modifications.add(readModification(line));
                        sawModification = true;
                    }
                    case 'E' -> {
                        entryPoint = readEnd(line);
                        ended = true;
                    }
                    default -> throw invalid("Registro desconhecido: " + type);
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Objeto, linha " + number + ": " + e.getMessage(), e);
            }
        }
        if (header == null || !ended) {
            throw invalid("Módulo exige registros H e E.");
        }
        return new Module(header, definitions, references, texts, modifications, entryPoint);
    }

    /** Lê um registro H com campos fixos ou separados por ^. */
    public Header readHeader(String record) {
        String line = normalize(record, 'H');
        if (line.length() != 19) {
            throw invalid("Registro H deve conter nome, endereço e tamanho.");
        }
        return new Header(name(line.substring(1, 7)), hex(line.substring(7, 13)),
                hex(line.substring(13, 19)));
    }

    /** Lê os pares nome/endereço de um registro D. */
    public List<Definition> readDefinitions(String record) {
        String line = normalize(record, 'D');
        if (line.length() < 13 || (line.length() - 1) % 12 != 0) {
            throw invalid("Registro D deve conter pares completos de nome e endereço.");
        }
        List<Definition> definitions = new ArrayList<>();
        for (int i = 1; i < line.length(); i += 12) {
            definitions.add(new Definition(name(line.substring(i, i + 6)), hex(line.substring(i + 6, i + 12))));
        }
        return List.copyOf(definitions);
    }

    /** Lê os nomes de símbolos externos de um registro R. */
    public List<String> readReferences(String record) {
        String line = normalize(record, 'R');
        if (line.length() < 7 || (line.length() - 1) % 6 != 0) {
            throw invalid("Registro R deve conter nomes completos de 6 caracteres.");
        }
        List<String> references = new ArrayList<>();
        for (int i = 1; i < line.length(); i += 6) {
            references.add(name(line.substring(i, i + 6)));
        }
        return List.copyOf(references);
    }

    /** Lê um registro T sem ajustar seu endereço ou alterar a memória. */
    public ObjectProgram.TextRecord readText(String record) {
        if (record == null) {
            throw invalid("Registro ausente.");
        }
        String line = record.strip();
        if (line.indexOf('^') >= 0) {
            String[] fields = line.split("\\^", -1);
            if (fields.length != 4 || !fields[0].equals("T")
                    || fields[1].length() != 6 || fields[2].length() != 2) {
                throw invalid("Campos do registro T inválidos.");
            }
            line = String.join("", fields);
        }
        if (line.length() < 9 || line.charAt(0) != 'T') {
            throw invalid("Registro T inválido.");
        }
        int address = hex(line.substring(1, 7));
        String sizeField = line.substring(7, 9);
        if (!sizeField.matches("[0-9A-Fa-f]{2}")) {
            throw invalid("Tamanho hexadecimal inválido no registro T.");
        }
        int size = Integer.parseInt(sizeField, 16);
        String data = line.substring(9);
        if (size < 1 || size > ObjectProgram.MAX_TEXT_RECORD_BYTES || data.length() != size * 2
                || !data.matches("[0-9A-Fa-f]+")) {
            throw invalid("Dados ou tamanho inválidos no registro T.");
        }
        return new ObjectProgram.TextRecord(address, HexFormat.of().parseHex(data));
    }

    /** Lê um registro M, com símbolo explícito ou relocação implícita do montador atual. */
    public Modification readModification(String record) {
        if (record == null) {
            throw invalid("Registro ausente.");
        }
        String line = record.strip();
        if (line.indexOf('^') >= 0) {
            String[] fields = line.split("\\^", -1);
            if ((fields.length != 3 && fields.length != 4) || !fields[0].equals("M")
                    || fields[1].length() != 6 || fields[2].length() != 2
                    || (fields.length == 4 && fields[3].isEmpty())) {
                throw invalid("Campos do registro M inválidos.");
            }
            line = String.join("", fields);
        }
        if (line.length() < 9 || line.charAt(0) != 'M') {
            throw invalid("Registro M inválido.");
        }
        int address = hex(line.substring(1, 7));
        String size = line.substring(7, 9);
        if (!size.matches("[0-9A-Fa-f]{2}")) {
            throw invalid("Tamanho hexadecimal inválido no registro M.");
        }
        int halfBytes = Integer.parseInt(size, 16);
        if (halfBytes == 0) {
            throw invalid("Registro M deve modificar pelo menos um meio-byte.");
        }
        Optional<SymbolAdjustment> adjustment = Optional.empty();
        if (line.length() > 9) {
            char sign = line.charAt(9);
            if ((sign != '+' && sign != '-') || line.length() == 10) {
                throw invalid("Registro M exige sinal e nome do símbolo.");
            }
            String symbol = name(line.substring(10));
            adjustment = Optional.of(new SymbolAdjustment(sign == '+' ? Operation.ADD : Operation.SUBTRACT, symbol));
        }
        return new Modification(address, halfBytes, adjustment);
    }

    /** Lê o endereço de entrada opcional de um registro E, sem relocá-lo. */
    public OptionalInt readEnd(String record) {
        String line = normalize(record, 'E');
        if (line.length() == 1) {
            return OptionalInt.empty();
        }
        if (line.length() != 7) {
            throw invalid("Registro E deve conter um endereço de 6 dígitos ou nenhum endereço.");
        }
        return OptionalInt.of(hex(line.substring(1)));
    }

    private static String normalize(String record, char type) {
        if (record == null) {
            throw invalid("Registro ausente.");
        }
        String line = record.stripLeading();
        if (type != 'R') {
            line = line.stripTrailing();
        }
        if (line.indexOf('^') >= 0) {
            String[] fields = line.split("\\^", -1);
            if (fields.length < 2 || !fields[0].equals(String.valueOf(type))) {
                throw invalid("Tipo ou separadores de registro inválidos.");
            }
            for (int i = 1; i < fields.length; i++) {
                if (fields[i].length() != 6) {
                    throw invalid("Campos separados por ^ devem ter 6 caracteres.");
                }
            }
            line = String.join("", fields);
        }
        if (line.isEmpty() || line.charAt(0) != type) {
            throw invalid("Tipo de registro inválido; esperado " + type + ".");
        }
        return line;
    }

    private static String name(String field) {
        String value = field.strip();
        try {
            ExternalSymbolTable.validateName(value);
        } catch (IllegalArgumentException e) {
            throw invalid("Nome inválido: " + value);
        }
        return value;
    }

    private static int hex(String field) {
        if (!field.matches("[0-9A-Fa-f]{6}")) {
            throw invalid("Campo hexadecimal inválido: " + field);
        }
        return Integer.parseInt(field, 16);
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: " + message);
    }
}
