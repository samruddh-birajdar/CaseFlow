package demo;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.annotation.SessionScope;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

@SpringBootApplication
public class App {
    public static void main(String[] args){ SpringApplication.run(App.class,args); }
}

@RestController
@SessionScope
@RequestMapping("/api")
class Desk {
    record Entry(String id,String title,int amount,String status,String note){}
    record Command(String id,String title,int amount,String action,String note){}
    private final List<Entry> rows = new ArrayList<>(List.of(
        new Entry("CF-1086","Duplicate card charge",24500,"Open",""),
        new Entry("CF-1085","ATM cash not received",8800,"Review","Evidence attached"),
        new Entry("CF-1084","Refund missing",13000,"Resolved","Evidence attached \u2192 Approved"),
        new Entry("CF-1083","Transfer delayed",5200,"Open",""),
        new Entry("CF-1082","Incorrect service fee",750,"Review","Evidence attached"),
        new Entry("CF-1081","Card payment declined",41200,"Resolved","Evidence attached \u2192 Approved")
    ));
    @GetMapping
    public synchronized List<Entry> list(){ return List.copyOf(rows); }

    void check(boolean ok){
        if(!ok) throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid operation");
    }

    @PostMapping
    public synchronized List<Entry> apply(@RequestBody Command c){
        check(c.id()!=null && c.id().matches("[A-Z0-9-]{1,30}"));
        var old = rows.stream().filter(e->e.id().equals(c.id())).findFirst().orElse(null);
        if("create".equals(c.action())){
            check(c.title()!=null && !c.title().isBlank() && c.title().length()<=60);
            check(c.amount()>0 && c.amount()<=10000000);
            if(old!=null){
                check(old.amount()==c.amount() && old.title().equals(c.title()));
                return list();
            }
            check(rows.size()<200);
            rows.addFirst(new Entry(c.id(),c.title(),c.amount(),"Open",""));
        } else {
            check(old!=null);
            check(c.note()!=null && !c.note().isBlank() && c.note().length()<=100);
            String next = switch(old.status()){
                case "Open" -> "Review";
                case "Review" -> "Resolved";
                default -> throw new ResponseStatusException(HttpStatus.CONFLICT);
            };
            check(next.equals(c.action()));
            String history = old.note().isEmpty()?c.note():old.note()+" → "+c.note();
            rows.set(rows.indexOf(old),new Entry(old.id(),old.title(),old.amount(),next,history));
        }
        return list();
    }
}
