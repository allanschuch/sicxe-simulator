package loader;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import model.hardware.Memory;

/**
 * Tabela global de seções de controle e símbolos definidos externamente (ESTAB).
 * Os endereços armazenados são absolutos na memória simulada.
 */
public final class ExternalSymbolTable {
    public enum Type { SD, LD }

    public record Entry(String name, String controlSection, int value, int length, Type type) { }

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    /** Registra uma seção e seu endereço de carga já calculado. */
    public void addSection(String name, int address, int length) {
        validateName(name);
        if (address < 0 || address >= Memory.MAX_MEMORY_SIZE || length < 0
                || (long) address + length > Memory.MAX_MEMORY_SIZE) {
            throw new IllegalArgumentException("ERR_MEMORY_OVERFLOW: seção fora da memória: " + name);
        }
        add(new Entry(name, name, address, length, Type.SD));
    }

    /** Registra uma definição pelo deslocamento a partir do início da seção. */
    public void addSymbol(String name, String sectionName, int offset) {
        validateName(name);
        Entry section = entries.get(sectionName);
        if (section == null || section.type() != Type.SD) {
            throw new IllegalArgumentException("Seção de controle não definida: " + sectionName);
        }
        if (offset < 0 || offset > section.length()) {
            throw new IllegalArgumentException("Deslocamento de símbolo fora da seção: " + name);
        }
        add(new Entry(name, sectionName, section.value() + offset, 0, Type.LD));
    }

    /** Procura uma seção ou definição externa pelo nome. */
    public Optional<Entry> find(String name) {
        return Optional.ofNullable(entries.get(name));
    }

    private void add(Entry entry) {
        if (entries.putIfAbsent(entry.name(), entry) != null) {
            throw new IllegalArgumentException("ERR_DUPLICATE_SYMBOL: " + entry.name());
        }
    }

    private static void validateName(String name) {
        if (name == null || !name.matches("[A-Z_][A-Z0-9_]{0,5}")) {
            throw new IllegalArgumentException("Nome deve ter de 1 a 6 caracteres (letras maiúsculas, números ou _).");
        }
    }
}
