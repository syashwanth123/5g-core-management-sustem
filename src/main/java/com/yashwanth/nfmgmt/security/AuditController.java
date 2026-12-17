package com.yashwanth.nfmgmt.security;

import java.util.*;
import java.time.Instant;
import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.Authentication;
import org.springframework.data.annotation.Id;

@RestController
public class AuditController {
    static final String TABLE="lab_audit";
    private final MongoTemplate db;
    public AuditController(MongoTemplate db){this.db=db;}
    public record Entry(@Id String id,String time,String actor,String role,String activity,String result,int status){}
    @GetMapping("/api/audit")
    public List<Entry> recent(){
        return db.find(new Query().with(Sort.by("time").descending()).limit(500),Entry.class,TABLE);
    }
    static String activity(HttpServletRequest r){
        String path=r.getRequestURI();
        if(path.matches("/api/live-amf/(check|apply)/(38412|38413)"))return "Live AMF "+path.split("/")[3]+" "+path.split("/")[4];
        if(path.equals("/login"))return "Sign in";
        if(path.equals("/logout"))return "Sign out";
        if(path.equals("/api/users"))return r.getAttribute("labEvent") instanceof String e?e:"Dashboard accounts";
        if(path.startsWith("/api/subscribers"))return "Subscribers";
        if(path.matches("/api/core/functions/(?i:amf|smf|upf)/restart"))return "Restart "+path.split("/")[4];
        if(path.matches("/api/monitoring/ues/(restart|recover)/00[123]"))
            return "UE "+path.substring(path.lastIndexOf('/')+1)+" "+path.split("/")[4];
        if(path.equals("/api/monitoring/ues/probe"))return "UE internet test";
        if(path.matches("/api/netconf/amf/(apply|validate|rollback)"))return "NETCONF "+path.substring(path.lastIndexOf('/')+1);
        if(path.startsWith("/restconf"))return "RESTCONF";
        if(path.startsWith("/api/alarms/")&&path.endsWith("/ack"))return "Acknowledge alarm";
        if(path.startsWith("/api/audit"))return "Audit history";
        return "Other resource";
    }
    static Authentication current(){return SecurityContextHolder.getContext().getAuthentication();}
    OncePerRequestFilter filter(){
        return new OncePerRequestFilter(){
            @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse s,FilterChain chain)
                    throws IOException,ServletException {
                Authentication before=current();
                boolean completed=false;
                try{
                    chain.doFilter(r,s);
                    completed=true;
                }finally{
                    try{capture(r,s,before,completed);}
                    catch(RuntimeException ex){System.err.println("Audit write failed: "+ex.getClass().getSimpleName());}
                }
            }
        };
    }
    void capture(HttpServletRequest r,HttpServletResponse s,Authentication before,boolean completed){
        int code=completed?s.getStatus():500;
        boolean denied=code==401||code==403;
        String method=r.getMethod();
        if(!denied&&!Set.of("POST","PUT","PATCH","DELETE").contains(method))return;
        String event=activity(r);
        boolean login=event.equals("Sign in"), logout=event.equals("Sign out");
        Authentication who=login?current():(logout?before:current());
        boolean known=who!=null&&who.getPrincipal() instanceof LabSecurity.Principal;
        boolean ok=code>=200&&code<300;
        if(login)ok=code==302&&known&&!Objects.toString(s.getHeader("Location"),"").contains("?error");
        if(logout)ok=code==302&&known;
        String role=known?who.getAuthorities().iterator().next().getAuthority().substring(5):"NONE";
        String actor=known?who.getName():"anonymous";
        String result=denied?"Denied":ok?"Accepted":"Failed";
        String verb=Set.of("GET","POST","PUT","PATCH","DELETE","HEAD").contains(method)?method:"OTHER";
        db.insert(new Entry(UUID.randomUUID().toString(),new java.time.format.DateTimeFormatterBuilder()
            .appendInstant(3).toFormatter().format(Instant.now()),actor,role,verb+" "+event,result,code),TABLE);
    }
}
