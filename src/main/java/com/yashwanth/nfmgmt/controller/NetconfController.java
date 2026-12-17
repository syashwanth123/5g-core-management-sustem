package com.yashwanth.nfmgmt.controller;

import com.yashwanth.nfmgmt.service.NetconfService;
import com.yashwanth.nfmgmt.service.NetconfService.Request;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;

@RestController
@RequestMapping("/api/netconf")
public class NetconfController {
    private final NetconfService service;
    public NetconfController(NetconfService service){this.service=service;}

    @GetMapping({"/config","/amf"})
    public ResponseEntity<?> read(jakarta.servlet.http.HttpServletRequest req){
        return call("read",null,req.getRequestURI().endsWith("/config"));
    }
    @PostMapping(value="/amf/{op:validate|apply|rollback}",consumes="application/json",headers="X-Netconf-UI=1")
    public ResponseEntity<?> edit(@PathVariable("op") String op,@RequestBody Request body){
        return call(op,body,false);
    }
    private ResponseEntity<?> call(String op,Request r,boolean xml){
        try{
            var result=service.execute(op,r);
            if(xml) return ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_XML)
                .body("<data xmlns='urn:ietf:params:xml:ns:netconf:base:1.0'>"+result.xml()+"</data>");
            return ResponseEntity.ok(result);
        }catch(IllegalArgumentException e){
            return ResponseEntity.badRequest().body(Map.of("message","Check IPv4 address and port (1–65535)."));
        }catch(Exception e){
            System.err.println("NETCONF "+op+" "+e.getClass().getSimpleName()+" "+e.getMessage());
            return ResponseEntity.status(502).body(Map.of("message","NETCONF operation unverified. Refresh before retrying and check the Spring Boot log."));
        }
    }
}
