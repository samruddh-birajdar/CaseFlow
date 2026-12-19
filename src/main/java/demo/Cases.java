package demo;
import java.time.*;
import java.util.*;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import org.hibernate.annotations.Immutable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Entity @Immutable
@Table(indexes=@Index(columnList="workspace,ref,pk"))
class History {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long pk;
    UUID workspace;
    String ref,actor,eventName,memo;
    Instant recorded=Instant.now();
    protected History(){}
    History(Item i,String actor,String event,String note){
        workspace=i.workspace;ref=i.ref;this.actor=actor;eventName=event;memo=note;
    }
}

@Service @Transactional
class Cases extends BaseDesk {
    final long hours;
    Cases(@Value("${sla.hours:24}") long hours){this.hours=hours;}
    public void initialize(UUID ws){
        if(db.find(Workspace.class,ws)==null)seed(ws);
    }
    public List<Entry> entries(UUID ws){return list(ws);}
    record Audit(String actor,String action,String note,Instant time){}
    public List<Audit> audit(UUID ws,String ref){
        return db.createQuery("from History where workspace=:w and ref=:r order by pk",History.class)
            .setParameter("w",ws).setParameter("r",ref).getResultStream()
            .map(h->new Audit(h.actor,h.eventName,h.memo,h.recorded)).toList();
    }
    record Transition(String from,String role){}
    static final Map<String,Transition> rules=Map.of(
        "Review",new Transition("Open","maker"),
        "Resolved",new Transition("Review","checker"));
    static void allow(boolean condition){if(!condition)throw new AccessDeniedException("Role conflict");}
    public List<Entry> apply(UUID ws,Command c,String actor,String role){
        lock(ws);
        var item=lookup(ws,c.id());
        if("create".equals(c.action())){
            allow("maker".equals(role));
            if(item!=null){
                check(item.title.equals(c.title()) && item.amount==c.amount());
                return list(ws);
            }
            item=create(ws,c,"Open");
            item.maker=actor;
            item.deadline=Instant.now().plus(Duration.ofHours(hours));
            db.persist(new History(item,actor,"Created",""));
            db.persist(new Escalation(item));
        }else{
            var rule=rules.get(c.action());
            check(rule!=null && item!=null);
            allow(rule.role().equals(role));
            check(rule.from().equals(item.status) && c.note()!=null && !c.note().isBlank());
            if("Resolved".equals(c.action()))allow(!actor.equals(item.maker));
            else item.maker=actor;
            item.status=c.action();
            item.note=item.note.isBlank()?c.note():item.note+" → "+c.note();
            db.persist(new History(item,actor,c.action(),c.note()));
        }
        return list(ws);
    }
}

@RestController @RequestMapping("/api")
class CaseController {
    final Cases cases;
    CaseController(Cases cases){this.cases=cases;}
    UUID workspace(Jwt jwt){return UUID.fromString(jwt.getClaimAsString("workspace"));}
    @GetMapping List<Entry> list(@AuthenticationPrincipal Jwt jwt){return cases.entries(workspace(jwt));}
    @GetMapping("/{ref}/history") List<Cases.Audit> history(@AuthenticationPrincipal Jwt jwt,@PathVariable String ref){
        return cases.audit(workspace(jwt),ref);
    }
    @PostMapping List<Entry> apply(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Command c){
        return cases.apply(workspace(jwt),c,jwt.getSubject(),jwt.getClaimAsString("scope"));
    }
}
