package loader;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Resolve as referências externas usando a ESTAB construída na primeira passagem.
 * Não altera os bytes dos módulos nem a memória da máquina.
 */
public final class ExternalReferenceResolver {
    public record ResolvedModification(ObjectProgramReader.Modification modification, OptionalInt symbolValue) { }

    public record ResolvedSection(LinkerPassOne.Section section, List<ResolvedModification> modifications) {
        public ResolvedSection {
            modifications = List.copyOf(modifications);
        }
    }

    /** Verifica registros R e associa aos registros M explícitos os valores encontrados na ESTAB. */
    public List<ResolvedSection> resolve(LinkerPassOne.Result firstPass) {
        if (firstPass == null) {
            throw new IllegalArgumentException("Resultado da primeira passagem ausente.");
        }
        List<ResolvedSection> sections = new ArrayList<>();
        for (LinkerPassOne.Section section : firstPass.sections()) {
            ObjectProgramReader.Module module = section.module();
            String sectionName = module.header().name();
            for (String reference : module.references()) {
                findValue(firstPass.symbols(), sectionName, reference);
            }
            List<ResolvedModification> modifications = new ArrayList<>();
            for (ObjectProgramReader.Modification modification : module.modifications()) {
                OptionalInt value = OptionalInt.empty();
                if (modification.adjustment().isPresent()) {
                    String symbol = modification.adjustment().orElseThrow().symbol();
                    value = OptionalInt.of(findValue(firstPass.symbols(), sectionName, symbol));
                }
                modifications.add(new ResolvedModification(modification, value));
            }
            sections.add(new ResolvedSection(section, modifications));
        }
        return List.copyOf(sections);
    }

    private static int findValue(ExternalSymbolTable symbols, String section, String name) {
        return symbols.find(name)
                .orElseThrow(() -> new IllegalArgumentException(
                        "ERR_UNDEFINED_SYMBOL: " + name + " (seção " + section + ")"))
                .value();
    }
}
