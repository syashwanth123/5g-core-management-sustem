package com.yashwanth.nfmgmt.controller;

import com.yashwanth.nfmgmt.service.YangService;
import java.util.List;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/restconf")
public class RestconfController {
    private static final String YANG = "application/yang-data+json";
    private static final String CORE = "/data/open5gs-management:core";
    private static final String AMF = CORE + "/amf";
    private final YangService service;
    public RestconfController(YangService service) { this.service = service; }

    @GetMapping(value={"","/"}, produces=YANG)
    public Map<String,Object> root() {
        return Map.of("ietf-restconf:restconf", Map.of("data",Map.of(),"operations",Map.of()));
    }

    @GetMapping(value={"/data",CORE}, produces={YANG,"application/json"})
    public ResponseEntity<?> core() throws Exception {
        return ResponseEntity.ok().header("Cache-Control","no-store")
            .header("X-Lab-Static-Resources","smf,upf")
            .body(Map.of("open5gs-management:core",service.getCoreConfiguration()));
    }

    @GetMapping(value=AMF, produces=YANG)
    public ResponseEntity<?> amf() throws Exception {
        var state = service.read();
        return ResponseEntity.ok().header("Cache-Control","no-store")
            .header("Accept-Patch",YANG).header("X-Lab-Writable",String.valueOf(state.writable()))
            .eTag(YangService.tag(state.running())).body(Map.of(YangService.AMF,state.running()));
    }

    @PutMapping(value=AMF, consumes=YANG)
    public ResponseEntity<Void> replace(@RequestBody Map<String,Object> body,
            @RequestHeader(value="If-Match",required=false) String tag) throws Exception {
        service.write(body,tag,true);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping(value=AMF, consumes=YANG)
    public ResponseEntity<Void> patch(@RequestBody Map<String,Object> body,
            @RequestHeader(value="If-Match",required=false) String tag) throws Exception {
        service.write(body,tag,false);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> error(Exception ex) {
        YangService.Problem p;
        if (ex instanceof YangService.Problem problem) p = problem;
        else if (ex instanceof HttpMessageNotReadableException)
            p = new YangService.Problem(400,"malformed-message","Expected a JSON object.");
        else {
            System.err.println("RESTCONF operation failed: " + ex.getClass().getSimpleName());
            p = new YangService.Problem(502,"operation-failed","NETCONF result unverified. Refresh before retrying.");
        }
        return ResponseEntity.status(p.status).contentType(MediaType.parseMediaType(YANG))
            .body(Map.of("ietf-restconf:errors",Map.of("error",List.of(Map.of(
                "error-type","application","error-tag",p.tag,"error-message",p.getMessage())))));
    }
}
