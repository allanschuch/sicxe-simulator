import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.nio.file.Files;
import java.nio.file.Path;
import loader.ObjectProgramReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ObjectProgramReaderTest {
    private final ObjectProgramReader reader = new ObjectProgramReader();

    @Test
    void readsCompleteModuleWithDefinitionsReferencesAndModifications() {
        String source = "HMAIN  000000000006\n"
                + "DVALUE 000003\n"
                + "REXT   \n"
                + "T00000006" + "031000000001\n"
                + "M00000105+EXT\n"
                + "E000000\n";
        var module = reader.readModule(source);
        assertEquals(new ObjectProgramReader.Header("MAIN", 0, 6), module.header());
        assertEquals(List.of(new ObjectProgramReader.Definition("VALUE", 3)), module.definitions());
        assertEquals(List.of("EXT"), module.references());
        assertArrayEquals(new byte[] { 3, 0x10, 0, 0, 0, 1 }, module.texts().get(0).getBytes());
        assertEquals("EXT", module.modifications().get(0).adjustment().orElseThrow().symbol());
        assertEquals(OptionalInt.of(0), module.entryPoint());
        assertThrows(UnsupportedOperationException.class, () -> module.references().add("OTHER"));
    }

    @Test
    void readsExistingObjectAndModuleWithoutEntryPoint() throws Exception {
        var module = reader.readModule(Files.readString(Path.of("test-programs", "addressing.obj")));
        assertEquals(new ObjectProgramReader.Header("ADDRS", 0x1000, 0x1025), module.header());
        assertEquals(3, module.texts().size());
        assertEquals(2, module.modifications().size());
        assertEquals(OptionalInt.of(0x1000), module.entryPoint());
        assertEquals(OptionalInt.empty(), reader.readModule("HSUB   000000000001\nE\n").entryPoint());
    }

    @Test
    void rejectsInvalidModuleOrderAndReportsLine() {
        for (String source : List.of("", "E", "HMAIN  000000000001", "HMAIN  000000000001\n"
                + "HOTHER 000000000001\nE", "HMAIN  000000000001\nE\nE",
                "HMAIN  000000000001\nT0000000100\nRNAME  \nE",
                "HMAIN  000000000001\nM00000005\nT0000000100\nE",
                "HMAIN  000000000001\nX\nE", "HMAIN  000000000001\nT00000001ZZ\nE")) {
            assertThrows(IllegalArgumentException.class, () -> reader.readModule(source), source);
        }
        var error = assertThrows(IllegalArgumentException.class,
                () -> reader.readModule("HMAIN  000000000001\nT00000001ZZ\nE"));
        assertTrue(error.getMessage().contains("linha 2"));
        assertTrue(error.getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        assertThrows(IllegalArgumentException.class, () -> reader.readModule(null));
    }

    @Test
    void readsHeadersIncludingExistingNonzeroOriginFormat() {
        ObjectProgramReader.Header expected = new ObjectProgramReader.Header("ADDRS", 0x1000, 0x1025);
        assertEquals(expected, reader.readHeader("HADDRS 001000001025"));
        assertEquals(expected, reader.readHeader("H^ADDRS ^001000^001025"));
    }

    @Test
    void readsMultipleDefinitionsInEitherNotation() {
        List<ObjectProgramReader.Definition> expected = List.of(
                new ObjectProgramReader.Definition("FIRST", 0x12),
                new ObjectProgramReader.Definition("SECOND", 0xabc));
        assertEquals(expected, reader.readDefinitions("DFIRST 000012SECOND000abc"));
        assertEquals(expected, reader.readDefinitions("D^FIRST ^000012^SECOND^000abc"));
    }

    @Test
    void readsExternalReferencesIncludingFinalPaddedName() {
        List<String> expected = List.of("FIRST", "SECOND", "LAST");
        assertEquals(expected, reader.readReferences("RFIRST SECONDLAST  "));
        assertEquals(expected, reader.readReferences("R^FIRST ^SECOND^LAST  "));
        assertEquals(List.of("SINGLE"), reader.readReferences("RSINGLE"));
        assertEquals(List.of("FIRST"), reader.readReferences("RFIRST "));
    }

    @Test
    void rejectsMalformedReferences() {
        for (String reference : List.of("R", "RFIRST BAD", "RFIRST       ",
                "RFIRST bad   ", "R^FIRST ^SECOND^", "R^FIRST ^LAST")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readReferences(reference), reference)
                    .getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        assertThrows(IllegalArgumentException.class, () -> reader.readReferences(null));
    }

    @Test
    void readsTextInBothNotationsAndAtTheMaximumSize() {
        for (String line : List.of("T00101E0143", "T^00101E^01^43")) {
            var text = reader.readText(line);
            assertEquals(0x101e, text.getAddress());
            assertArrayEquals(new byte[] { 0x43 }, text.getBytes());
        }
        var maximum = reader.readText("T0000001E" + "ab".repeat(30));
        assertEquals(30, maximum.getBytes().length);
        assertEquals((byte) 0xab, maximum.getBytes()[29]);
    }

    @Test
    void rejectsMalformedTextRecords() {
        for (String text : List.of("", "M0000010143", "T000001", "T00000G0143",
                "T0000010G43", "T00000100", "T0000010243", "T000001014Z",
                "T0000011F" + "00".repeat(31), "T^000001^01^", "T^00000101^43",
                "T^000001^01^43^00")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readText(text), text)
                    .getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        assertThrows(IllegalArgumentException.class, () -> reader.readText(null));
    }

    @Test
    void readsModificationsWithAndWithoutExternalSymbols() {
        var implicit = new ObjectProgramReader.Modification(1, 5, Optional.empty());
        var addition = new ObjectProgramReader.Modification(0x18, 6, Optional.of(
                new ObjectProgramReader.SymbolAdjustment(ObjectProgramReader.Operation.ADD, "EXT")));
        var subtraction = new ObjectProgramReader.Modification(0x20, 5, Optional.of(
                new ObjectProgramReader.SymbolAdjustment(ObjectProgramReader.Operation.SUBTRACT, "OTHER")));
        assertEquals(implicit, reader.readModification("M00000105"));
        assertEquals(implicit, reader.readModification("M^000001^05"));
        assertEquals(addition, reader.readModification("M00001806+EXT"));
        assertEquals(addition, reader.readModification("M^000018^06^+EXT"));
        assertEquals(subtraction, reader.readModification("M00002005-OTHER"));
        assertEquals(subtraction, reader.readModification("M^000020^05^-OTHER"));
    }

    @Test
    void rejectsMalformedModifications() {
        for (String modification : List.of("", "T00000105", "M0000010", "M00000G05", "M0000010G",
                "M00000100", "M00000105+", "M00000105*EXT", "M00000105+TOOLONG",
                "M^000001^05^", "M^00000105^+EXT", "M^000001^05^+EXT^EXTRA")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readModification(modification),
                    modification).getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        assertThrows(IllegalArgumentException.class, () -> reader.readModification(null));
    }

    @Test
    void readsEndWithOrWithoutEntryAddress() {
        assertEquals(OptionalInt.empty(), reader.readEnd("E"));
        assertEquals(OptionalInt.of(0), reader.readEnd("E000000"));
        assertEquals(OptionalInt.of(0x1000), reader.readEnd("E001000"));
        assertEquals(OptionalInt.of(0xabcdef), reader.readEnd("E^abcdef"));
    }

    @Test
    void rejectsMalformedEndRecords() {
        for (String end : List.of("", "H001000", "E00100", "E0010000", "E00100G", "E^",
                "E^001000^000001", "E00^1000")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readEnd(end), end)
                    .getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        assertThrows(IllegalArgumentException.class, () -> reader.readEnd(null));
    }

    @Test
    void rejectsMalformedRecordsWithoutReturningPartialDefinitions() {
        for (String header : List.of("", "TADDRS 001000001025", "HADDRS 00100000102",
                "HADDRS 00100Z001025", "Hbad   001000001025", "H^ADDRS ^001000001025")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readHeader(header), header)
                    .getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        for (String definition : List.of("D", "DFIRST 000012BROKEN", "DFIRST 000012SECOND00000G",
                "D^FIRST ^000012^SECOND000abc", "D^FIRST ^000012^")) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.readDefinitions(definition),
                    definition).getMessage().contains("ERR_INVALID_RECORD_TYPE"));
        }
        assertThrows(IllegalArgumentException.class, () -> reader.readHeader(null));
    }
}
