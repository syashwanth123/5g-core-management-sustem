package com.yashwanth.nfmgmt.service;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LabMetricsTest {
    Map<String,Object> parse(String body) {
        return MonitoringService.parse(body,Map.of("sessions","metric"));
    }
    @Test void zeroIsValid() {
        var data=parse("metric 0");
        assertEquals(0.0,data.get("sessions"));
        assertEquals("OK",data.get("metricsStatus"));
    }
    @Test void ignoreEmptyLabelsAndOtherSlices() {
        var data=parse("""
            metric{plmnid="",snssai=""} 27
            metric{plmnid="99970",snssai="2"} 9
            metric{plmnid="11111",snssai="1"} 5
            metric{plmnid="99970",snssai="1"} 3
            """);
        assertEquals(3.0,data.get("sessions"));
    }
    @Test void selectInternet() {
        assertEquals(3.0,parse("metric{dnn=\"ims\"} 4\nmetric{dnn=\"internet\"} 3").get("sessions"));
    }
    @Test void rejectAmbiguousCounts() {
        var data=parse("metric{fiveqi=\"9\"} 2\nmetric{fiveqi=\"5\"} 3");
        assertNull(data.get("sessions"));
        assertEquals("PARTIAL",data.get("metricsStatus"));
    }
    @Test void noFalseZeroOnOutage() {
        var data=parse("");
        assertNull(data.get("sessions"));
        assertEquals("UNAVAILABLE",data.get("metricsStatus"));
    }
    @Test void ignoreInvalidSamples() {
        assertEquals(2.0,parse("metric NaN\nmetric Infinity\nmetric bad\nmetric 2 100").get("sessions"));
    }
}
