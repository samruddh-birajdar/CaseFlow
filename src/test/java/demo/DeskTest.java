package demo;
import java.util.*;
import java.time.Instant;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest(properties="spring.quartz.auto-startup=false") @AutoConfigureMockMvc
class DeskTest {
    @DynamicPropertySource static void credentials(DynamicPropertyRegistry r){
        var encoder=new BCryptPasswordEncoder(4);
        String a=encoder.encode("one"), b=encoder.encode("two");
        r.add("maker.hash",()->a);r.add("checker.hash",()->b);
    }
    @Autowired Cases cases;
    @Autowired EscalationWorker worker;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    UUID ws=UUID.randomUUID();
    Command create=new Command("A","Issue",42,"create","");
    Command submit=new Command("A","",0,"Review","Evidence");
    Command resolve=new Command("A","",0,"Resolved","Approved");
    @BeforeEach void init(){cases.initialize(ws);cases.apply(ws,create,"alex","maker");}
    @Test void separation(){
        assertThrows(ResponseStatusException.class,()->cases.apply(ws,resolve,"lee","checker"));
        cases.apply(ws,submit,"alex","maker");
        assertThrows(AccessDeniedException.class,()->cases.apply(ws,resolve,"alex","checker"));
        assertThrows(AccessDeniedException.class,()->cases.apply(ws,resolve,"alex","maker"));
        cases.apply(ws,resolve,"lee","checker");
        assertEquals("Evidence → Approved",cases.entries(ws).getFirst().note());
        assertThrows(ResponseStatusException.class,()->cases.apply(ws,resolve,"lee","checker"));
        worker.drain(Instant.now().plusSeconds(90000));
        assertEquals(3,cases.audit(ws,"A").size());
    }
    @Test void race(){
        var count=IntStream.range(0,10).parallel().filter(i->{
            try{cases.apply(ws,submit,"alex","maker");return true;}
            catch(ResponseStatusException e){return false;}
        }).count();
        assertEquals(1,count);
        assertEquals(2,cases.audit(ws,"A").size());
    }
    @Test void escalation(){
        var now=Instant.now().plusSeconds(90000);
        worker.drain(now);worker.drain(now);
        assertEquals(2,cases.audit(ws,"A").size());
        assertEquals("Escalated",cases.audit(ws,"A").getLast().action());
    }
    @Test void backoff(){
        var now=Instant.now().plusSeconds(60);
        jdbc.update("insert into escalation(item_id,due,finished,failures) values(-1,current_timestamp,false,0)");
        for(int offset:new int[]{0,1,30,90,210,1000})worker.drain(now.plusSeconds(offset));
        assertEquals(4,jdbc.queryForObject("select failures from escalation where item_id=-1 and finished=true",Integer.class));
    }
    @Test void tokens()throws Exception{
        mvc.perform(get("/api")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api").header("Authorization","Bearer bogus")).andExpect(status().isUnauthorized());
        mvc.perform(post("/token").contentType("application/json").content("{\"user\":\"maker\",\"password\":\"wrong\"}"))
            .andExpect(status().isUnauthorized());
        var response=mvc.perform(post("/token").contentType("application/json").content("{\"user\":\"maker\",\"password\":\"one\"}"))
            .andExpect(status().isOk()).andReturn().getResponse();
        var auth="Bearer "+new ObjectMapper().readTree(response.getContentAsString()).get("token").asText();
        mvc.perform(get("/api").header("Authorization",auth)).andExpect(status().isOk());
        mvc.perform(post("/api").header("Authorization",auth).contentType("application/json")
            .content("{\"action\":\"Resolved\",\"id\":\"CF-1085\",\"note\":\"test\"}")).andExpect(status().isForbidden());
    }
}
