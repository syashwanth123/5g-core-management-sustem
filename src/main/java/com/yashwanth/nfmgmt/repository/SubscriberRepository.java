package com.yashwanth.nfmgmt.repository;

import com.yashwanth.nfmgmt.model.Subscriber;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface SubscriberRepository
        extends MongoRepository<Subscriber, String> {

    Optional<Subscriber> findByImsi(String imsi);
}
