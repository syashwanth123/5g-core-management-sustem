package com.yashwanth.nfmgmt.security;

import com.mongodb.client.MongoCollection;
import static com.mongodb.client.model.Filters.eq;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import static org.springframework.http.HttpMethod.*;

@Configuration
public class LabSecurity {
    static final Set<String> READS=Set.of("/api/monitoring/metrics","/api/monitoring/ues",
        "/api/netconf/amf","/restconf/data/open5gs-management:core/amf");
    static final Set<String> ROLES=Set.of("ADMIN","OPERATOR","VIEWER");
    static final Path DIR=Path.of(System.getProperty("user.home"),".config","5g-mgmt");
    final MongoCollection<Document> accounts;
    public LabSecurity(MongoTemplate mongo){
        accounts=mongo.getCollection("lab_dashboard_users");
    }
    static class Principal extends User {
        final String revision;
        final long created=System.currentTimeMillis();
        Principal(Document d){
            super(d.getString("_id"),d.getString("hash"),List.of(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+d.getString("role"))));
            revision=d.getString("revision");
        }
    }
    @Bean PasswordEncoder labPasswords(){
        return new Pbkdf2PasswordEncoder("",16,600000,
            Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    }
    @Bean UserDetailsService labUsers() throws IOException {
        Path seed=DIR.resolve("admin.seed");
        if(Files.exists(seed)){
            String hash=Files.readString(seed).trim();
            if(!hash.matches("[a-f0-9]{96}"))throw new IOException("Invalid admin seed");
            if(accounts.find(eq("_id","admin")).first()==null)
                accounts.insertOne(new Document("_id","admin").append("hash",hash).append("role","ADMIN")
                    .append("enabled",true).append("revision",UUID.randomUUID().toString()));
            else System.err.println("Existing dashboard admin retained. Use the existing password.");
            Files.delete(seed);
        }
        return name->{
            var d=accounts.find(eq("_id",name)).first();
            if(d==null||!Boolean.TRUE.equals(d.get("enabled"))||!ROLES.contains(d.getString("role")))
                throw new UsernameNotFoundException("Invalid account");
            return new Principal(d);
        };
    }
    static boolean local(HttpServletRequest r){
        return Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(r.getRemoteAddr());
    }
    static boolean agent(HttpServletRequest r,String key){
        String h=r.getHeader("X-Lab-Reader");
        return local(r)&&"GET".equals(r.getMethod())&&READS.contains(r.getRequestURI())&&h!=null
            &&MessageDigest.isEqual(h.getBytes(StandardCharsets.UTF_8),key.getBytes(StandardCharsets.UTF_8));
    }
    @Bean SecurityFilterChain labChain(HttpSecurity http, AuditController audit) throws Exception {
        String key=Files.readString(DIR.resolve("reader.key")).trim();
        if(!key.matches("[a-f0-9]{64}"))throw new IOException("Invalid launcher key");
        var login=new LoginUrlAuthenticationEntryPoint("/login");
        http.addFilterBefore(audit.filter(),org.springframework.security.web.csrf.CsrfFilter.class).requestCache(c->c.disable())
            .formLogin(f->f.loginPage("/login").loginProcessingUrl("/login").failureUrl("/login?error").defaultSuccessUrl("/",true).permitAll())
            .logout(l->l.logoutSuccessUrl("/login?logout").invalidateHttpSession(true).deleteCookies("LABSESSION"))
            .exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->{
                if(Set.of("/","/index.html").contains(r.getRequestURI()))login.commence(r,s,x);
                else s.setStatus(401);
            }).accessDeniedHandler((r,s,x)->s.setStatus(403)))
            .addFilterBefore(new OncePerRequestFilter(){
                @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse s,FilterChain c)
                    throws IOException,ServletException {
                    if(!local(r)){s.setStatus(403);return;}
                    var auth=SecurityContextHolder.getContext().getAuthentication();
                    if(auth!=null && auth.getPrincipal() instanceof Principal p){
                        var d=accounts.find(eq("_id",p.getUsername())).first();
                        if(d==null||!Boolean.TRUE.equals(d.get("enabled"))||
                            !Objects.equals(d.get("revision"),p.revision)||
                            System.currentTimeMillis()-p.created>=8*3600000L){
                            if(r.getSession(false)!=null)r.getSession(false).invalidate();
                            SecurityContextHolder.clearContext();
                        }
                    }
                    c.doFilter(r,s);
                }
            },UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(a->a
              .requestMatchers(GET,READS.toArray(String[]::new)).access((auth,ctx)->
                  new AuthorizationDecision(agent(ctx.getRequest(),key)||auth.get().getPrincipal() instanceof Principal))
              .requestMatchers(GET,"/","/index.html","/api/session","/api/core/status","/api/core/functions",
                  "/api/snmp/status","/api/netconf/config","/api/alarms","/api/alarms/export.csv",
                  "/restconf","/restconf/","/restconf/data","/restconf/data/open5gs-management:core").authenticated()
              .requestMatchers(POST,"/api/alarms/*/ack","/api/monitoring/ues/probe",
                  "/api/monitoring/ues/restart/*","/api/monitoring/ues/recover/*").hasAnyRole("OPERATOR","ADMIN")
              .requestMatchers(GET,"/api/audit").hasRole("ADMIN")
              .requestMatchers(POST,"/api/live-amf/**").hasRole("ADMIN")
              .requestMatchers("/api/users","/api/users/**","/api/subscribers","/api/subscribers/**",
                  "/api/core/functions/*/restart","/api/netconf/amf/*","/restconf/data/open5gs-management:core/amf").hasRole("ADMIN")
              .anyRequest().denyAll());
        return http.build();
    }
}
