package com.yashwanth.nfmgmt.service;

import com.yashwanth.nfmgmt.model.Subscriber;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class SubscriberService {

    private final MongoTemplate mongoTemplate;

    public SubscriberService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public List<Subscriber> getAllSubscribers() {

        System.out.println("Mongo database: "
                + mongoTemplate.getDb().getName());

        System.out.println("Subscribers count: "
                + mongoTemplate.getCollection("subscribers").countDocuments());

        List<Document> documents =
                mongoTemplate.getCollection("subscribers")
                        .find()
                        .into(new ArrayList<>());

        return documents.stream()
                .map(this::mapSubscriber)
                .toList();
    }

    public Subscriber getSubscriberByImsi(String imsi) {

        Document document =
                mongoTemplate.getCollection("subscribers")
                        .find(new Document("imsi", imsi))
                        .first();

        if (document == null) {
            return null;
        }

        return mapSubscriber(document);
    }

    private Subscriber mapSubscriber(Document document) {

        Subscriber subscriber = new Subscriber();

        subscriber.setImsi(document.getString("imsi"));
        subscriber.setImeisv(document.getString("imeisv"));

        List<String> msisdn =
                (List<String>) document.get("msisdn");

        if (msisdn != null && !msisdn.isEmpty()) {
            subscriber.setMsisdn(msisdn.get(0));
        }

        Document security =
                (Document) document.get("security");

        if (security != null) {
            subscriber.setK(security.getString("k"));
            subscriber.setOpc(security.getString("opc"));
            subscriber.setAmf(security.getString("amf"));
        }

        List<Document> slices =
                (List<Document>) document.get("slice");

        if (slices != null && !slices.isEmpty()) {

            Document slice = slices.get(0);

            subscriber.setSst(slice.getInteger("sst"));

            List<Document> sessions =
                    (List<Document>) slice.get("session");

            if (sessions != null && !sessions.isEmpty()) {

                Document session = sessions.get(0);

                subscriber.setDnn(session.getString("name"));

                Document qos =
                        (Document) session.get("qos");

                if (qos != null) {

                    subscriber.setQosIndex(
                            qos.getInteger("index")
                    );

                    Document arp =
                            (Document) qos.get("arp");

                    if (arp != null) {
                        subscriber.setArpPriority(
                                arp.getInteger("priority_level")
                        );
                    }
                }

                Document ambr =
                        (Document) session.get("ambr");

                if (ambr != null) {

                    Document downlink =
                            (Document) ambr.get("downlink");

                    Document uplink =
                            (Document) ambr.get("uplink");

                    if (downlink != null) {
                        Number value =
                                (Number) downlink.get("value");

                        if (value != null) {
                            subscriber.setDownlinkAmbr(
                                    value.longValue()
                            );
                        }
                    }

                    if (uplink != null) {
                        Number value =
                                (Number) uplink.get("value");

                        if (value != null) {
                            subscriber.setUplinkAmbr(
                                    value.longValue()
                            );
                        }
                    }
                }
            }
        }

        return subscriber;
    }
	
    private static void check(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
    private static boolean validRate(Long rate) {
        return rate != null && rate > 0 && rate <= Integer.MAX_VALUE;
    }
    private static void validateNew(Subscriber s) {
        check(s.getImsi()!=null && s.getImsi().matches("[0-9]{15}"), "IMSI requires 15 digits.");
        check(s.getMsisdn()!=null && s.getMsisdn().matches("[0-9]{1,15}"), "Check MSISDN.");
        check(s.getImeisv()!=null && s.getImeisv().matches("[0-9]{16}"), "IMEISV requires 16 digits.");
        check(s.getK()!=null && s.getK().matches("[0-9a-fA-F]{32}"), "K requires 32 hex characters without quotes.");
        check(s.getOpc()!=null && s.getOpc().matches("[0-9a-fA-F]{32}"), "OPc requires 32 hex characters without quotes.");
        check(s.getAmf()!=null && s.getAmf().matches("[0-9a-fA-F]{4}"), "AMF requires 4 hex characters.");
        check(s.getDnn()!=null && !s.getDnn().isBlank(), "Enter a DNN.");
        check(s.getSst()!=null && s.getSst()>0 && s.getSst()<=255, "Check SST.");
        check(s.getQosIndex()!=null && s.getQosIndex()>0 && s.getQosIndex()<=255, "Check QoS index.");
        check(s.getArpPriority()!=null && s.getArpPriority()>=1 && s.getArpPriority()<=15, "ARP must be 1 to 15.");
        check(validRate(s.getDownlinkAmbr()) && validRate(s.getUplinkAmbr()), "AMBR must be 1 to 2147483647.");
    }
    public Subscriber createSubscriber(Subscriber subscriber) {
        validateNew(subscriber);

    Document document = new Document();

    document.put("schema_version", 1);

    document.put("imsi", subscriber.getImsi());
    document.put("msisdn",
            List.of(subscriber.getMsisdn()));

    document.put("imeisv", subscriber.getImeisv());

    // Security information
    Document security = new Document();

    security.put("k", subscriber.getK());
    security.put("opc", subscriber.getOpc());
    security.put("amf", subscriber.getAmf());
    security.put("sqn", 481L);

    document.put("security", security);

    // Subscriber status
    document.put("subscriber_status", 0);
    document.put("operator_determined_barring", 0);
    document.put("network_access_mode", 0);
    document.put("access_restriction_data", 32);
    document.put("subscribed_rau_tau_timer", 12);

    // AMBR
    Document downlinkAmbr = new Document()
            .append("value", Math.toIntExact(subscriber.getDownlinkAmbr()))
            .append("unit", 3);

    Document uplinkAmbr = new Document()
            .append("value", Math.toIntExact(subscriber.getUplinkAmbr()))
            .append("unit", 3);

    Document ambr = new Document()
            .append("downlink", downlinkAmbr)
            .append("uplink", uplinkAmbr);

    document.put("ambr", ambr);

    // QoS
    Document arp = new Document()
            .append("priority_level", subscriber.getArpPriority())
            .append("pre_emption_capability", 1)
            .append("pre_emption_vulnerability", 1);

    Document qos = new Document()
            .append("arp", arp)
            .append("index", subscriber.getQosIndex());

    // Session
    Document session = new Document()
            .append("name", subscriber.getDnn())
            .append("type", 1)
            .append("qos", qos)
            .append("ambr", ambr)
            .append("pcc_rule", List.of());

    // Slice
    Document slice = new Document()
            .append("sst", subscriber.getSst())
            .append("default_indicator", true)
            .append("session", List.of(session));

    document.put("slice", List.of(slice));

    mongoTemplate.getCollection("subscribers")
            .insertOne(document);

    return subscriber;
}
	public boolean deleteSubscriber(String imsi) {

    var result =
            mongoTemplate.getCollection("subscribers")
                    .deleteOne(new Document("imsi", imsi));

    return result.getDeletedCount() > 0;
}
}
