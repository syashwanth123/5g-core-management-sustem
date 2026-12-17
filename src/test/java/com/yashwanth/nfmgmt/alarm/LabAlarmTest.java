package com.yashwanth.nfmgmt.alarm;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LabAlarmTest {
    // Only implement repository calls used by the service. No database connection.
    final Map<String,Alarm> rows = new LinkedHashMap<>();
    final AlarmRepository repo = (AlarmRepository) java.lang.reflect.Proxy.newProxyInstance(
        AlarmRepository.class.getClassLoader(), new Class<?>[]{AlarmRepository.class},
        (proxy, method, args) -> switch (method.getName()) {
            case "save" -> {
                Alarm a = (Alarm)args[0];
                rows.put(a.id(), a);
                yield a;
            }
            case "findById" -> Optional.ofNullable(rows.get(args[0]));
            case "findByResolvedIsNullOrderByOpenedDesc" ->
                rows.values().stream().filter(a -> a.resolved()==null).toList();
            case "findTop200ByResolvedIsNotNullOrderByResolvedDesc" ->
                rows.values().stream().filter(a -> a.resolved()!=null).limit(200).toList();
            default -> throw new UnsupportedOperationException(method.getName());
        });
    final AlarmService service = new AlarmService(repo);
    void sample(String code, Boolean fault) {
        service.sample(Map.of(code,new AlarmService.Reading("Warning","Test",fault)), "");
    }
    String open() {
        sample("Probe",true);
        sample("Probe",true);
        return rows.keySet().iterator().next();
    }
    @Test void requiresTwoReadings() {
        sample("Probe",true);
        assertTrue(rows.isEmpty());
        sample("Probe",true);
        assertEquals(1,rows.size());
    }
    @Test void healthyInterruptsPending() {
        sample("Probe",true);
        sample("Probe",false);
        sample("Probe",true);
        assertTrue(rows.isEmpty());
    }
    @Test void pingIsImmediate() {
        sample("ue/ping/003",true);
        assertEquals(1,rows.size());
    }
    @Test void unknownDoesNotResolve() {
        String id=open();
        sample("Probe",null);
        assertNull(rows.get(id).resolved());
    }
    @Test void acknowledgementPersists() {
        String id=open();
        assertTrue(service.ack(id));
        String when=rows.get(id).acknowledged();
        assertNotNull(when);
        assertTrue(service.ack(id));
        sample("Probe",true);
        assertEquals(when,rows.get(id).acknowledged());
        assertEquals(1,rows.size());
    }
    @Test void recoveryPreservesHistory() {
        String id=open();
        sample("Probe",false);
        assertNotNull(rows.get(id).resolved());
        assertFalse(service.ack(id));
        assertEquals(1,((List<?>)service.overview().get("rows")).size());
    }
    @Test void rejectsUnknownId() { assertFalse(service.ack("absent")); }
    @Test void probeTimestampSurvivesBlankScan() {
        service.sample(Map.of(),"2026-12-17T10:00:00Z");
        service.sample(Map.of(),"");
        assertEquals("2026-12-17T10:00:00Z",service.overview().get("probe"));
    }
}
