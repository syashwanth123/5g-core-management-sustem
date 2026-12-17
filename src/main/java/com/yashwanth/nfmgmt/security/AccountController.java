package com.yashwanth.nfmgmt.security;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.ResponseEntity;
import static com.mongodb.client.model.Filters.eq;
import org.bson.Document;
import java.util.*;

@RestController
public class AccountController {
    private final LabSecurity lab;
    private final PasswordEncoder passwords;
    public AccountController(LabSecurity lab,PasswordEncoder passwords){this.lab=lab;this.passwords=passwords;}
    @GetMapping("/api/session")
    public Map<String,String> session(Authentication a,CsrfToken token){
        return Map.of("name",a.getName(),"role",a.getAuthorities().iterator().next().getAuthority().substring(5),
            "header",token.getHeaderName(),"csrf",token.getToken());
    }
    record Info(String name,String role,boolean enabled){}
    public record Change(String name,String password,String role,Boolean enabled,String operation){}
    @GetMapping("/api/users")
    public List<Info> users(){
        var result=new ArrayList<Info>();
        for(var d:lab.accounts.find())result.add(new Info(d.getString("_id"),d.getString("role"),d.getBoolean("enabled",false)));
        return result;
    }
    @PostMapping("/api/users")
    public synchronized ResponseEntity<?> change(@RequestBody Change r,Authentication auth,jakarta.servlet.http.HttpServletRequest request){
        String name=r.name(),op=r.operation();
        if(name==null||!name.matches("[a-z][a-z0-9_-]{2,31}")||op==null)return error("Invalid username.");
        request.setAttribute("labEvent",switch(op){
            case "reset" -> "Reset password for "+name;
            case "create" -> "Create account "+name;
            case "access" -> "Change access for "+name+(LabSecurity.ROLES.contains(java.util.Objects.toString(r.role(),""))?" "+r.role():"")+" enabled="+r.enabled();
            default -> "Account update";
        });
        var d=lab.accounts.find(eq("_id",name)).first();
        boolean create="create".equals(op);
        if(create && d!=null)return error("Username already exists.");
        if(!create && d==null)return error("Unknown user.");
        if(create||"reset".equals(op)){
            String pw=r.password();
            if(pw==null||pw.isBlank()||pw.length()<15||pw.length()>128)return error("Use a password of 15 to 128 characters.");
            if(create){
                if(r.role()==null||!LabSecurity.ROLES.contains(r.role()))return error("Invalid role.");
                d=new Document("_id",name).append("role",r.role()).append("enabled",true);
            }
            d.put("hash",passwords.encode(pw));
        }else if("access".equals(op)){
            if(name.equals(auth.getName())||name.equals("admin"))return error("Your account and the primary admin are protected.");
            if(r.role()==null||!LabSecurity.ROLES.contains(r.role())||r.enabled()==null)return error("Invalid access.");
            d.put("enabled",r.enabled());d.put("role",r.role());
        }else return error("Invalid operation.");
        d.put("revision",UUID.randomUUID().toString());
        if(create)lab.accounts.insertOne(d);else lab.accounts.replaceOne(eq("_id",name),d);
        return ResponseEntity.ok(Map.of("message","Saved. Changed accounts must sign in again."));
    }
    private ResponseEntity<?> error(String msg){return ResponseEntity.badRequest().body(Map.of("message",msg));}
}
