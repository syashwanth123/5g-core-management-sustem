package com.yashwanth.nfmgmt.controller;

import com.yashwanth.nfmgmt.service.Open5gsAdapter;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/core")
public class CoreController {
    private static final Map<String,String> SERVICES = Map.of(
        "AMF","open5gs-amfd","SMF","open5gs-smfd","UPF","open5gs-upfd");
    private final Open5gsAdapter adapter;

    public CoreController(Open5gsAdapter adapter) { this.adapter = adapter; }

    static String health(Collection<String> states) {
        if (states.isEmpty() || states.contains("UNKNOWN")) return "UNKNOWN";
        if (states.stream().allMatch("RUNNING"::equals)) return "RUNNING";
        if (states.stream().allMatch("STOPPED"::equals)) return "STOPPED";
        return "DEGRADED";
    }

    @GetMapping("/status")
    public Map<String,Object> getCoreStatus() {
        var functions = getNetworkFunctions();
        return Map.of("managementService","UP","open5gs",health(functions.values()),
            "functions", functions, "mcc","999","mnc","70","upfSubnet","10.45.0.0/16");
    }

    @GetMapping("/functions")
    public Map<String,String> getNetworkFunctions() {
        var states = new TreeMap<String,String>();
        SERVICES.forEach((name,unit) -> states.put(name,adapter.getServiceStatus(unit)));
        return states;
    }

    @PostMapping("/functions/{function}/restart")
    public Map<String,String> restartFunction(@PathVariable("function") String function) {
        String name = function.toUpperCase(Locale.ROOT);
        String unit = SERVICES.get(name);
        if (unit==null) return Map.of("status","ERROR","message","Unknown function: "+function);
        return Map.of("function",name,"service",unit,"status",adapter.restartService(unit));
    }
}
