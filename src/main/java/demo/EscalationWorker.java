package demo;
import jakarta.persistence.*;
import java.time.*;
import java.util.*;
import org.quartz.*;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Autowired;

@Entity
@Table(indexes=@Index(columnList="finished,due"))
class Escalation {
    @Id Long itemId;
    Instant due;
    int failures;
    boolean finished;
    protected Escalation(){}
    Escalation(Item item){itemId=item.pk;due=item.deadline;}
}

// Quartz provides ticks only. The database owns pending work across restarts.
@Component
public class EscalationWorker {
    @PersistenceContext EntityManager db;
    final TransactionTemplate tx;
    EscalationWorker(TransactionTemplate tx){this.tx=tx;}
    @Bean JobDetail escalationJob(){
        return JobBuilder.newJob(Tick.class).withIdentity("escalate").storeDurably().build();
    }
    @Bean Trigger escalationTrigger(JobDetail escalationJob){
        return TriggerBuilder.newTrigger().forJob(escalationJob)
            .withSchedule(SimpleScheduleBuilder.repeatSecondlyForever(30)).build();
    }
    @DisallowConcurrentExecution
    public static class Tick implements Job {
        @Autowired EscalationWorker worker;
        public void execute(JobExecutionContext context){worker.drain(Instant.now());}
    }
    public void drain(Instant now){
        var ids=tx.execute(t->db.createQuery("select itemId from Escalation where finished=false and due<=:now order by due",Long.class)
            .setParameter("now",now).setMaxResults(50).getResultList());
        for(var id:ids){
            try{
                tx.executeWithoutResult(t->{
                    var task=db.find(Escalation.class,id,LockModeType.PESSIMISTIC_WRITE);
                    if(task.finished || task.due.isAfter(now))return;
                    var item=Objects.requireNonNull(db.find(Item.class,id,LockModeType.PESSIMISTIC_WRITE));
                    if(!item.escalated && !item.status.equals("Resolved")){
                        item.escalated=true;
                        db.persist(new History(item,"scheduler","Escalated","SLA expired"));
                    }
                    task.finished=true;
                });
            }catch(RuntimeException failure){
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Escalation failed for {}",id,failure);
                tx.executeWithoutResult(t->{
                    var task=db.find(Escalation.class,id,LockModeType.PESSIMISTIC_WRITE);
                    if(task.finished || task.due.isAfter(now))return;
                    task.failures++;
                    task.finished=task.failures>=4;
                    task.due=now.plusSeconds(30L<<(task.failures-1));
                });
            }
        }
    }
}
