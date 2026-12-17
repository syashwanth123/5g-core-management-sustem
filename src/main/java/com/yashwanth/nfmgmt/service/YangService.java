package com.yashwanth.nfmgmt.service;

import com.yashwanth.nfmgmt.service.NetconfService.Amf;
import com.yashwanth.nfmgmt.service.NetconfService.Request;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class YangService {
    private final NetconfService netconf;
    private static final Set<String> FIELDS = Set.of("enabled", "address", "port");
    public static final String AMF = "open5gs-management:amf";

    public YangService(NetconfService netconf) { this.netconf = netconf; }

    public static class Problem extends RuntimeException {
        public final int status;
        public final String tag;
        public Problem(int status, String tag, String message) {
            super(message);
            this.status = status;
            this.tag = tag;
        }
    }

    public NetconfService.Result read() throws Exception {
        return netconf.execute("read", null);
    }

    public Map<String,Object> getCoreConfiguration() throws Exception {
        return Map.of("amf", read().running(),
            "smf", Map.of("enabled", true, "address", "127.0.0.4"),
            "upf", Map.of("enabled", true, "address", "127.0.0.7"));
    }

    public static String tag(Amf a) {
        return "\"" + a.enabled() + "-" + a.address() + "-" + a.port() + "\"";
    }

    static Amf merge(Map<String,Object> body, Amf old, boolean replace) {
        if (body.size()!=1 || !(body.get(AMF) instanceof Map<?,?> m) || m.isEmpty())
            throw new Problem(400,"malformed-message","Supply one nonempty open5gs-management:amf object.");
        if (!FIELDS.containsAll(m.keySet()))
            throw new Problem(400,"unknown-element","Allowed fields are enabled, address and port.");
        if (replace && !m.keySet().equals(FIELDS))
            throw new Problem(400,"missing-element","PUT requires all three AMF fields.");
        Object e = m.containsKey("enabled") ? m.get("enabled") : old.enabled();
        Object a = m.containsKey("address") ? m.get("address") : old.address();
        Object p = m.containsKey("port") ? m.get("port") : old.port();
        if (e instanceof Boolean enabled && a instanceof String address && p instanceof Integer port) {
            try { return new Amf(enabled,address,port); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new Problem(400,"invalid-value","Use a boolean, an IPv4 address and an integer port from 1 to 65535.");
    }

    public void write(Map<String,Object> body, String expected, boolean replace) throws Exception {
        if (expected == null || expected.isBlank())
            throw new Problem(428,"missing-attribute","GET the AMF resource and send its ETag in If-Match.");
        var state = read();
        if (!state.writable()) throw new Problem(403,"access-denied","Commits are disabled.");
        var old = state.running();
        if (!tag(old).equals(expected))
            throw new Problem(412,"operation-failed","AMF changed. Refresh before editing.");
        var next = merge(body,old,replace);
        try {
            var result = netconf.execute("apply",new Request(next.enabled(),next.address(),next.port(),old));
            if (!next.equals(result.running())) throw new Problem(502,"operation-failed","Read-back mismatch.");
        } catch (IllegalStateException ex) {
            if ("Configuration changed. Refresh first.".equals(ex.getMessage()))
                throw new Problem(409,"in-use","Running or candidate changed. Refresh first.");
            throw ex;
        }
    }
}
