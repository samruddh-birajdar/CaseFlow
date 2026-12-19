package demo;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.web.server.ResponseStatusException;
class DeskTest {
    Desk desk=new Desk();
    Desk.Command add=new Desk.Command("NEW","Test",42,"create","");
    @Test void concurrentRetries(){
        java.util.stream.IntStream.range(0,50).parallel().forEach(i->desk.apply(add));
        assertEquals(7,desk.list().size());
        assertThrows(ResponseStatusException.class,()->desk.apply(new Desk.Command("NEW","Test",43,"create","")));
    }
    @Test void rejectNegative(){
        assertThrows(ResponseStatusException.class,()->desk.apply(new Desk.Command("X","Test",-1,"create","")));
    }
    @Test void workflow(){
        desk.apply(add);
        var close = new Desk.Command("NEW","Test",42,"Resolved","Approved");
        assertThrows(ResponseStatusException.class,()->desk.apply(close));
        desk.apply(new Desk.Command("NEW","Test",42,"Review","Checked"));
        desk.apply(close);
        assertEquals("Checked → Approved",desk.list().getFirst().note());
        assertThrows(ResponseStatusException.class,()->desk.apply(close));
    }
}
