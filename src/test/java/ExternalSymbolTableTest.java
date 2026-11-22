import loader.ExternalSymbolTable;
import model.hardware.Memory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExternalSymbolTableTest {
    @Test
    void storesSectionsAndRelocatedDefinitions() {
        ExternalSymbolTable table = new ExternalSymbolTable();
        table.addSection("MAIN", 0x4000, 0x30);
        table.addSection("SUB", 0x4030, 0x10);
        table.addSymbol("ENTRY", "SUB", 0x05);

        assertEquals(new ExternalSymbolTable.Entry("MAIN", "MAIN", 0x4000, 0x30,
                ExternalSymbolTable.Type.SD), table.find("MAIN").orElseThrow());
        assertEquals(new ExternalSymbolTable.Entry("ENTRY", "SUB", 0x4035, 0,
                ExternalSymbolTable.Type.LD), table.find("ENTRY").orElseThrow());
        assertTrue(table.find("MISSING").isEmpty());
    }

    @Test
    void rejectsDuplicatesAcrossSectionsAndSymbolsWithoutReplacingTheOriginal() {
        ExternalSymbolTable table = new ExternalSymbolTable();
        table.addSection("MAIN", 0x4000, 0x30);
        table.addSymbol("ENTRY", "MAIN", 1);

        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> table.addSymbol("MAIN", "MAIN", 2)).getMessage().contains("ERR_DUPLICATE_SYMBOL"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> table.addSection("ENTRY", 0x5000, 1)).getMessage().contains("ERR_DUPLICATE_SYMBOL"));
        assertThrows(IllegalArgumentException.class, () -> table.addSymbol("ENTRY", "MAIN", 3));
        assertEquals(0x4001, table.find("ENTRY").orElseThrow().value());
    }

    @Test
    void rejectsInvalidSectionsAndDefinitions() {
        ExternalSymbolTable table = new ExternalSymbolTable();
        table.addSection("LAST", Memory.MAX_MEMORY_SIZE - 1, 1);
        assertThrows(IllegalArgumentException.class,
                () -> table.addSection("OVER", Memory.MAX_MEMORY_SIZE - 1, 2));
        assertThrows(IllegalArgumentException.class, () -> table.addSection("BAD", 0, -1));
        assertThrows(IllegalArgumentException.class, () -> table.addSection("TOOLONG", 0, 1));
        assertThrows(IllegalArgumentException.class, () -> table.addSymbol("A", "UNKNOWN", 0));
        assertThrows(IllegalArgumentException.class, () -> table.addSymbol("A", "LAST", -1));
        assertThrows(IllegalArgumentException.class, () -> table.addSymbol("A", "LAST", 2));
        assertTrue(table.find("OVER").isEmpty());
        assertTrue(table.find("A").isEmpty());
    }
}
