package loader;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import model.hardware.Memory;
import model.machine.SICXEMachine;

/** Carrega uma imagem já ligada e completamente relocada, sem aplicar novas modificações. */
public final class AbsoluteLoader {
    public int load(LinkingLoaderEngine.PreparedProgram program, SICXEMachine machine) {
        if (program == null || machine == null || program.images().isEmpty()) {
            throw new IllegalArgumentException("Imagem absoluta e máquina são obrigatórias.");
        }
        List<byte[]> contents = new ArrayList<>();
        BitSet occupied = new BitSet(Memory.MAX_MEMORY_SIZE);
        boolean entryInitialized = false;
        for (SectionImageBuilder.Image image : program.images()) {
            if (image == null) {
                throw new IllegalArgumentException("Imagem de seção ausente.");
            }
            byte[] bytes = image.getBytes();
            int address = image.getLoadAddress();
            if (address < 0 || (long) address + bytes.length > Memory.MAX_MEMORY_SIZE) {
                throw new IllegalArgumentException("ERR_MEMORY_OVERFLOW: imagem absoluta fora da memória.");
            }
            int collision = occupied.nextSetBit(address);
            if (collision >= 0 && collision < address + bytes.length) {
                throw new IllegalArgumentException("Imagens absolutas de seções sobrepostas.");
            }
            occupied.set(address, address + bytes.length);
            long entryOffset = (long) program.entryPoint() - address;
            if (entryOffset >= 0 && entryOffset < bytes.length) {
                entryInitialized = image.isInitialized((int) entryOffset);
            }
            contents.add(bytes);
        }
        if (!entryInitialized) {
            throw new IllegalArgumentException("Entrada absoluta não aponta para bytes carregados.");
        }

        machine.reset();
        for (int section = 0; section < program.images().size(); section++) {
            int address = program.images().get(section).getLoadAddress();
            byte[] bytes = contents.get(section);
            for (int i = 0; i < bytes.length; i++) {
                machine.getMemory().writeByte(address + i, bytes[i]);
            }
        }
        machine.getRegisters().setPC(program.entryPoint());
        return program.entryPoint();
    }
}
