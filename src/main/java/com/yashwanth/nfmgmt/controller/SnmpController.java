package com.yashwanth.nfmgmt.controller;

import com.yashwanth.nfmgmt.service.SnmpService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/snmp")
public class SnmpController {
    private final SnmpService snmpService;
    public SnmpController(SnmpService snmpService) { this.snmpService=snmpService; }

    @GetMapping("/status")
    public Map<String,Object> getSnmpStatus() { return snmpService.status(); }
}
