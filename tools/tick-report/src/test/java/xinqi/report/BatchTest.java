package xinqi.report;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.Test;
import java.time.LocalDate;
import static org.junit.Assert.*;

public class BatchTest {
    @Test public void countsDocumentsNotLotsAndUsesChosenDay() {
        Main.Batch batch = new Main.Batch();
        Document doc = new Document("_id", new ObjectId()).append("actionDay", "20261127")
                .append("tradingDay", "20261130").append("instrumentID", "rb2701")
                .append("volume", 3500);
        batch.add(doc, "tradingDay");
        batch.add(new Document(doc).append("_id", new ObjectId()), "tradingDay");
        assertEquals(2L, (long) batch.counts.get(LocalDate.of(2026,11,30)).get("rb2701"));
        assertEquals(1, batch.counts.size());
        Main.Batch other = new Main.Batch();
        other.add(doc, "actionDay");
        assertTrue(other.counts.containsKey(LocalDate.of(2026,11,27)));
    }

    @Test public void malformedDocumentsAreCountedButNotAssignedToMadeUpDays() {
        Main.Batch batch = new Main.Batch();
        Document doc = new Document("_id", new ObjectId()).append("instrumentID", "a2309");
        batch.add(doc, "tradingDay");
        batch.add(doc.append("tradingDay", "20260230"), "tradingDay");
        batch.add(doc.append("tradingDay", "20260301").append("instrumentID", ""), "tradingDay");
        assertEquals(3, batch.invalid);
        assertEquals(3, batch.size);
        assertTrue(batch.counts.isEmpty());
        assertEquals(doc.getObjectId("_id").toHexString(), batch.lastId);
    }
}
