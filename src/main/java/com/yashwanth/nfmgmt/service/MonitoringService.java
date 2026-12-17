package com.yashwanth.nfmgmt.service;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Service;

@Service
public class MonitoringService {
    private final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2)).build();
    private static final String AM = "fivegs_amffunction_";
    private static final String SM = "fivegs_smffunction_sm_";
    private static final String UP = "fivegs_upffunction_";

    public Map<String,Object> getMetrics() {
        var result = new LinkedHashMap<String,Object>();
        result.put("amf", read("127.0.0.5", Map.of(
            "gnbs","gnb", "registeredSubscribers",AM+"rm_registeredsubnbr",
            "registrationRequests",AM+"rm_reginitreq",
            "successfulRegistrations",AM+"rm_reginitsucc",
            "authenticationRequests",AM+"amf_authreq",
            "authenticationRejects",AM+"amf_authreject")));
        result.put("smf", read("127.0.0.4", Map.of(
            "activeSessions",SM+"sessionnbr",
            "pduSessionRequests",SM+"pdusessioncreationreq",
            "successfulPduSessions",SM+"pdusessioncreationsucc",
            "qosFlows",SM+"qos_flow_nbr","pfcpPeers","pfcp_peers_active")));
        result.put("upf", read("127.0.0.7", Map.of(
            "activeSessions",UP+"upf_sessionnbr",
            "n4SessionRequests",UP+"sm_n4sessionestabreq",
            "qosFlows",UP+"upf_qosflows","pfcpPeers","pfcp_peers_active")));
        result.put("collectedAt", Instant.now().toString());
        return result;
    }

    private Map<String,Object> read(String host, Map<String,String> fields) {
        var request = HttpRequest.newBuilder(URI.create("http://"+host+":9090/metrics"))
            .timeout(Duration.ofSeconds(3)).GET().build();
        try {
            var response = client.send(request,HttpResponse.BodyHandlers.ofString());
            if (response.statusCode()==200) return parse(response.body(), fields);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException e) {
            System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,host,e);
        }
        return parse("", fields);
    }

    // Scope PLMN and slice to this lab. Preserve every matching series for inspection.
    private static final Pattern SAMPLE = Pattern.compile(
        "^([a-zA-Z0-9_:]+)(\\{.*?\\})?\\s+(\\S+)(?:\\s+-?[0-9]+)?$");
    static boolean matches(String labels,String key,String value) {
        var m = Pattern.compile("(?:\\{|,)\\s*"+key+"=\"([^\"]*)\"").matcher(labels);
        return !m.find() || value.equals(m.group(1));
    }

    static Map<String,Object> parse(String body,Map<String,String> fields) {
        var out = new LinkedHashMap<String,Object>();
        var series = new TreeMap<String,Map<String,Double>>();
        var missing = new ArrayList<String>();
        for (var field : fields.entrySet()) {
            String key = field.getKey();
            var samples = new TreeMap<String,Double>();
            var selected = new ArrayList<Double>();
            for (String line : body.lines().toList()) {
                var m = SAMPLE.matcher(line.trim());
                if (!m.matches() || !field.getValue().equals(m.group(1))) continue;
                String labels = Objects.toString(m.group(2),"{}");
                try {
                    double v = Double.parseDouble(m.group(3));
                    if (!Double.isFinite(v)) continue;
                    samples.put(labels,v);
                    if (matches(labels,"plmnid","99970") && matches(labels,"snssai","1")
                            && matches(labels,"dnn","internet")) selected.add(v);
                } catch (NumberFormatException ignored) { /* invalid sample */ }
            }
            // Never silently sum overlapping or ambiguous series.
            if (selected.size()==1) out.put(key,selected.get(0));
            else {
                out.put(key,null);
                missing.add(key);
            }
            if (!samples.isEmpty()) series.put(key,samples);
        }
        out.put("series",series);
        out.put("missingOrAmbiguous",missing);
        out.put("metricsStatus",series.isEmpty() ? "UNAVAILABLE" :
                missing.isEmpty() ? "OK" : "PARTIAL");
        return out;
    }
}
