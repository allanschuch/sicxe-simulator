package loader;

/** Aplica registros M a uma cópia da imagem temporária de uma seção. */
public final class ModificationApplier {
    public SectionImageBuilder.Image apply(SectionImageBuilder.Image image,
            ExternalReferenceResolver.ResolvedSection resolvedSection) {
        if (image == null || resolvedSection == null || !image.belongsTo(resolvedSection.section())) {
            throw new IllegalArgumentException("Imagem e modificações devem pertencer à mesma seção.");
        }
        byte[] bytes = image.getBytes();
        for (ExternalReferenceResolver.ResolvedModification resolved : resolvedSection.modifications()) {
            ObjectProgramReader.Modification modification = resolved.modification();
            int halfBytes = modification.halfBytes();
            if (halfBytes < 1 || halfBytes > 6) {
                throw invalid("Registro M deve modificar de 1 a 6 meios-bytes.");
            }
            int offset = modification.address();
            int byteCount = (halfBytes + 1) / 2;
            if (offset < 0 || (long) offset + byteCount > bytes.length) {
                throw invalid("Registro M fora da seção.");
            }
            for (int i = 0; i < byteCount; i++) {
                if (!image.isInitialized(offset + i)) {
                    throw invalid("Registro M aponta para bytes não inicializados.");
                }
            }

            long original = 0;
            for (int i = 0; i < byteCount; i++) {
                original = (original << 8) | (bytes[offset + i] & 0xFF);
            }
            long mask = (1L << (halfBytes * 4)) - 1;
            long value = original & mask;
            if (modification.adjustment().isPresent()) {
                if (resolved.symbolValue().isEmpty()) {
                    throw new IllegalArgumentException("ERR_UNDEFINED_SYMBOL: "
                            + modification.adjustment().orElseThrow().symbol());
                }
                long adjustment = resolved.symbolValue().getAsInt();
                if (modification.adjustment().orElseThrow().operation() == ObjectProgramReader.Operation.SUBTRACT) {
                    adjustment = -adjustment;
                }
                value = (value + adjustment) & mask;
            } else {
                if (resolved.symbolValue().isPresent() || (halfBytes != 5 && halfBytes != 6)) {
                    throw invalid("Relocação implícita exige campo de 5 ou 6 meios-bytes.");
                }
                long delta = (long) resolvedSection.section().address()
                        - resolvedSection.section().module().header().startAddress();
                value += delta;
                if (value < 0 || value > mask) {
                    throw new IllegalArgumentException("Overflow de relocação na posição "
                            + String.format("%06X", offset));
                }
            }
            long result = (original & ~mask) | value;
            for (int i = byteCount - 1; i >= 0; i--) {
                bytes[offset + i] = (byte) result;
                result >>>= 8;
            }
        }
        return image.withBytes(bytes);
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException("ERR_INVALID_RECORD_TYPE: " + message);
    }
}
