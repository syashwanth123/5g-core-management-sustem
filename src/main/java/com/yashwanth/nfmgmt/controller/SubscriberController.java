package com.yashwanth.nfmgmt.controller;

import com.yashwanth.nfmgmt.model.Subscriber;
import com.yashwanth.nfmgmt.model.SubscriberResponse;
import com.yashwanth.nfmgmt.service.SubscriberService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/subscribers")
public class SubscriberController {

    private final SubscriberService subscriberService;

    public SubscriberController(SubscriberService subscriberService) {
        this.subscriberService = subscriberService;
    }

    @GetMapping
    public List<SubscriberResponse> getAllSubscribers() {

        return subscriberService.getAllSubscribers()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @GetMapping("/{imsi}")
    public SubscriberResponse getSubscriber(
            @PathVariable String imsi) {

        Subscriber subscriber =
                subscriberService.getSubscriberByImsi(imsi);

        if (subscriber == null) {
            return null;
        }

        return toResponse(subscriber);
    }

    private SubscriberResponse toResponse(Subscriber subscriber) {

        SubscriberResponse response =
                new SubscriberResponse();

        response.setImsi(subscriber.getImsi());
        response.setMsisdn(subscriber.getMsisdn());
        response.setImeisv(subscriber.getImeisv());
        response.setAmf(subscriber.getAmf());

        response.setDnn(subscriber.getDnn());
        response.setSst(subscriber.getSst());

        response.setQosIndex(subscriber.getQosIndex());
        response.setArpPriority(subscriber.getArpPriority());

        response.setDownlinkAmbr(
                subscriber.getDownlinkAmbr()
        );

        response.setUplinkAmbr(
                subscriber.getUplinkAmbr()
        );

        return response;
    }
	@PostMapping
public org.springframework.http.ResponseEntity<?> createSubscriber(@RequestBody Subscriber subscriber) {
    try {
        return org.springframework.http.ResponseEntity.ok(toResponse(subscriberService.createSubscriber(subscriber)));
    } catch (IllegalArgumentException invalid) {
        return org.springframework.http.ResponseEntity.badRequest().body("Check subscriber fields, credential format and AMBR.");
    } catch (com.mongodb.MongoWriteException write) {
        if (write.getError().getCode()!=11000) throw write;
        return org.springframework.http.ResponseEntity.status(409).body("Subscriber already exists. Check IMSI.");
    }
}
    @DeleteMapping("/{imsi}")
public String deleteSubscriber(
        @PathVariable String imsi) {

    boolean deleted =
            subscriberService.deleteSubscriber(imsi);

    if (deleted) {
        return "Subscriber " + imsi + " deleted successfully";
    }

    return "Subscriber " + imsi + " not found";
}
}
