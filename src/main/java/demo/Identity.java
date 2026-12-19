package demo;

import java.util.*;
import java.time.Instant;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

@Configuration
class SecurityConfig {
    @Bean SecretKey signingKey()throws Exception{
        var generator=KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        return generator.generateKey();
    }
    @Bean JwtDecoder decoder(SecretKey key){
        var decoder=NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("caseflow"));
        return decoder;
    }
    @Bean JwtEncoder encoder(SecretKey key){return new NimbusJwtEncoder(new ImmutableSecret<>(key));}
    @Bean SecurityFilterChain security(HttpSecurity http)throws Exception{
        return http.csrf(c->c.disable())
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a.requestMatchers("/api","/api/**").authenticated().anyRequest().permitAll())
            .oauth2ResourceServer(o->o.jwt(j->{})).build();
    }
}

@RestController
class Identity {
    final JwtEncoder encoder;
    final Cases cases;
    final String makerHash,checkerHash;
    final boolean sandbox;
    Identity(JwtEncoder encoder,Cases cases,@Value("${maker.hash:}") String maker,
             @Value("${checker.hash:}") String checker,@Value("${demo.enabled:false}") boolean sandbox){
        if(sandbox && (!maker.isBlank()||!checker.isBlank())) throw new IllegalStateException("Disable demo mode for private credentials");
        this.encoder=encoder;this.cases=cases;this.makerHash=maker;this.checkerHash=checker;this.sandbox=sandbox;
        if(!sandbox && (maker.isBlank()||checker.isBlank()||maker.equals(checker)))
            throw new IllegalStateException("Configure distinct MAKER_HASH and CHECKER_HASH or opt into DEMO_ENABLED");
    }
    record Login(String user,String password){}
    @PostMapping(value="/token",consumes="application/json")
    Map<String,String> login(@RequestBody Login login,HttpSession session){
        if(!Set.of("maker","checker").contains(Objects.toString(login.user(),"")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        String expected=login.user().equals("maker")?makerHash:checkerHash;
        if(!sandbox && (login.password()==null || !new BCryptPasswordEncoder().matches(login.password(),expected)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        UUID ws=new UUID(0,1);
        if(sandbox){
            synchronized(session){
                ws=(UUID)session.getAttribute("ws");
                if(ws==null){ws=UUID.randomUUID();session.setAttribute("ws",ws);}
            }
        }
        cases.initialize(ws);
        var now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer("caseflow").subject(login.user())
            .claim("scope",login.user()).claim("workspace",ws.toString())
            .issuedAt(now).expiresAt(now.plusSeconds(900)).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        return Map.of("token",encoder.encode(JwtEncoderParameters.from(header,claims)).getTokenValue());
    }
}
