package loader;

import java.util.ArrayList;
import java.util.List;

/**
 * Calcula a disposição das seções e constrói a ESTAB, sem modificar a máquina.
 */
public final class LinkerPassOne {
    public record Section(ObjectProgramReader.Module module, int address) { }

    public record Result(ExternalSymbolTable symbols, List<Section> sections) {
        public Result {
            sections = List.copyOf(sections);
        }
    }

    /**
     * Aloca teoricamente cada módulo em sequência a partir de programAddress.
     * Os endereços de D são deslocamentos relativos ao início da seção.
     */
    public Result prepare(List<ObjectProgramReader.Module> modules, int programAddress) {
        if (modules == null || modules.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos um módulo objeto.");
        }
        ExternalSymbolTable symbols = new ExternalSymbolTable();
        List<Section> sections = new ArrayList<>();
        int sectionAddress = programAddress;
        for (ObjectProgramReader.Module module : modules) {
            if (module == null || module.header() == null) {
                throw new IllegalArgumentException("Módulo ou cabeçalho ausente.");
            }
            ObjectProgramReader.Header header = module.header();
            symbols.addSection(header.name(), sectionAddress, header.length());
            for (ObjectProgramReader.Definition definition : module.definitions()) {
                symbols.addSymbol(definition.name(), header.name(), definition.address());
            }
            sections.add(new Section(module, sectionAddress));
            sectionAddress += header.length();
        }
        return new Result(symbols, sections);
    }
}
