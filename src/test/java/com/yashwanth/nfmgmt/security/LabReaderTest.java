package com.yashwanth.nfmgmt.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.junit.jupiter.api.Assertions.*;

class LabReaderTest {
    static final String METRICS="/api/monitoring/metrics";
    static final String KEY="a".repeat(64);
    boolean allowed(String host,String method,String path,String value) {
        var req=new MockHttpServletRequest(method,path);
        req.setRemoteAddr(host);
        if(value!=null) req.addHeader("X-Lab-Reader",value);
        return LabSecurity.agent(req,KEY);
    }
    @Test void localMetricsRead() { assertTrue(allowed("127.0.0.1","GET",METRICS,KEY)); }
    @Test void ipv6Loopback() { assertTrue(allowed("::1","GET","/api/monitoring/ues",KEY)); }
    @Test void remoteDenied() { assertFalse(allowed("192.0.2.1","GET",METRICS,KEY)); }
    @Test void writeDenied() { assertFalse(allowed("127.0.0.1","POST",METRICS,KEY)); }
    @Test void missingKeyDenied() { assertFalse(allowed("127.0.0.1","GET",METRICS,null)); }
    @Test void wrongKeyDenied() { assertFalse(allowed("127.0.0.1","GET",METRICS,"b".repeat(64))); }
    @Test void sensitiveReadsDenied() {
        for(String path:new String[]{"/api/users","/api/audit","/api/subscribers"})
            assertFalse(allowed("127.0.0.1","GET",path,KEY));
    }
}
