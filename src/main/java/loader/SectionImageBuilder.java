package loader;

import assembler.ObjectProgram;
import java.util.BitSet;
import model.hardware.Memory;

/** Prepara os registros T de uma seção em uma imagem temporária. */
public final class SectionImageBuilder {
    public enum TextAddressMode {
        SECTION_RELATIVE,
        ASSEMBLY_ADDRESS
    }

    public static final class Image {
        private final LinkerPassOne.Section section;
        private final byte[] bytes;
        private final BitSet initialized;

        private Image(LinkerPassOne.Section section, byte[] bytes, BitSet initialized) {
            this.section = section;
            this.bytes = bytes;
            this.initialized = initialized;
        }

        public int getLoadAddress() { return section.address(); }

        public byte[] getBytes() { return bytes.clone(); }

        public boolean isInitialized(int offset) {
            if (offset < 0 || offset >= bytes.length) {
                throw new IllegalArgumentException("Deslocamento fora da imagem da seção.");
            }
            return initialized.get(offset);
        }

        boolean belongsTo(LinkerPassOne.Section other) { return section.equals(other); }

        Image withBytes(byte[] updated) {
            return new Image(section, updated.clone(), (BitSet) initialized.clone());
        }
    }

    /**
     * Prepara uma imagem sem alterar a memória da VM.
     * O modo indica se T usa deslocamentos da seção ou endereços de montagem.
     */
    public Image build(LinkerPassOne.Section section, TextAddressMode mode) {
        if (section == null || section.module() == null || section.module().header() == null || mode == null) {
            throw new IllegalArgumentException("Informe uma seção e o modo dos endereços de T.");
        }
        ObjectProgramReader.Module module = section.module();
        ObjectProgramReader.Header header = module.header();
        int length = header.length();
        if (length < 0 || section.address() < 0 || section.address() >= Memory.MAX_MEMORY_SIZE
                || (long) section.address() + length > Memory.MAX_MEMORY_SIZE) {
            throw new IllegalArgumentException("ERR_MEMORY_OVERFLOW: seção fora da memória: " + header.name());
        }

        byte[] image = new byte[length];
        BitSet initialized = new BitSet(length);
        for (ObjectProgram.TextRecord text : module.texts()) {
            byte[] data = text.getBytes();
            long offset = (long) text.getAddress()
                    - (mode == TextAddressMode.ASSEMBLY_ADDRESS ? header.startAddress() : 0);
            if (data.length < 1 || data.length > ObjectProgram.MAX_TEXT_RECORD_BYTES
                    || offset < 0 || offset + data.length > length) {
                throw new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: registro T fora da seção "
                        + header.name() + ".");
            }
            int start = (int) offset;
            int collision = initialized.nextSetBit(start);
            if (collision >= 0 && collision < start + data.length) {
                throw new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: registros T sobrepostos na seção "
                        + header.name() + ".");
            }
            System.arraycopy(data, 0, image, start, data.length);
            initialized.set(start, start + data.length);
        }
        return new Image(section, image, initialized);
    }
}
