package loader;

import java.util.List;
import java.util.OptionalInt;

/** Calcula o endereço de execução sem modificar a máquina. */
public final class EntryPointResolver {
    /**
     * Usa para cada seção o mesmo modo de endereçamento escolhido para seus registros T.
     * Sem endereço em E, usa o início da primeira seção; se houver vários, usa o último.
     */
    public int resolve(LinkerPassOne.Result firstPass, List<SectionImageBuilder.TextAddressMode> modes) {
        if (firstPass == null || firstPass.sections().isEmpty() || modes == null
                || modes.size() != firstPass.sections().size()) {
            throw new IllegalArgumentException("Informe a primeira passagem e um modo para cada seção.");
        }
        int entry = firstPass.sections().get(0).address();
        for (int i = 0; i < firstPass.sections().size(); i++) {
            LinkerPassOne.Section section = firstPass.sections().get(i);
            SectionImageBuilder.TextAddressMode mode = modes.get(i);
            if (mode == null) {
                throw new IllegalArgumentException("Modo de endereçamento ausente para a seção "
                        + section.module().header().name() + ".");
            }
            ObjectProgramReader.Module module = section.module();
            OptionalInt address = module.entryPoint();
            if (address.isEmpty()) {
                continue;
            }
            long offset = (long) address.getAsInt()
                    - (mode == SectionImageBuilder.TextAddressMode.ASSEMBLY_ADDRESS
                            ? module.header().startAddress() : 0);
            if (offset < 0 || offset >= module.header().length()) {
                throw new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: entrada fora da seção "
                        + module.header().name() + ".");
            }
            entry = section.address() + (int) offset;
        }
        return entry;
    }
}
