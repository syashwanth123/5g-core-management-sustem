package com.yashwanth.nfmgmt.service;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.snmp4j.*;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;
import org.springframework.stereotype.Service;

@Service
public class SnmpService {
    private static final String[] FIELDS = {"systemDescription","systemObjectId",
            "agentUptime","systemContact","systemName","systemLocation"};

    public Map<String,Object> status() {
        Map<String,Object> data = new LinkedHashMap<>();
        data.put("protocol","SNMP");
        data.put("version","SNMPv2c");
        data.put("agent","127.0.0.1:161");
        for (String field : FIELDS) data.put(field,null);
        try {
            data.put("status",query(data));
        } catch (IOException | RuntimeException ex) {
            data.put("status","ERROR");
            System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
                    "Local SNMP read failed: " + ex.getClass().getSimpleName());
        }
        data.put("checkedAt", Instant.now().toString());
        return data;
    }

    public String getSystemDescription() {
        Object text = status().get("systemDescription");
        return text == null ? "SNMP NO RESPONSE" : text.toString();
    }

    private String query(Map<String,Object> data) throws IOException {
        var target = new CommunityTarget<UdpAddress>();
        target.setAddress(new UdpAddress("127.0.0.1/161"));
        target.setCommunity(new OctetString(System.getenv().getOrDefault("SNMP_COMMUNITY","public")));
        target.setVersion(SnmpConstants.version2c);
        target.setTimeout(1500);
        target.setRetries(1);
        PDU request = new PDU();
        request.setType(PDU.GET);
        for (int i=1; i<=FIELDS.length; i++)
            request.add(new VariableBinding(new OID("1.3.6.1.2.1.1."+i+".0")));
        var transport = new DefaultUdpTransportMapping();
        Snmp client = new Snmp(transport);
        try {
            transport.listen();
            var event = client.get(request,target);
            if (event==null || event.getResponse()==null) return "TIMEOUT";
            PDU response = event.getResponse();
            if (response.getErrorStatus()!=0) {
                data.put("errorCode",response.getErrorStatus());
                return "ERROR";
            }
            int count=0;
            for (int i=0; i<FIELDS.length && i<response.size(); i++) {
                var item=response.get(i);
                if (item==null || !request.get(i).getOid().equals(item.getOid())
                        || item.getVariable()==null || item.getVariable() instanceof org.snmp4j.smi.Null) continue;
                data.put(FIELDS[i],item.toValueString());
                count++;
            }
            return count==FIELDS.length ? "AVAILABLE" : "PARTIAL";
        } finally {
            client.close();
        }
    }
}
