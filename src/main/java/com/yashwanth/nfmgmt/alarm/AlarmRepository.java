package com.yashwanth.nfmgmt.alarm;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AlarmRepository extends MongoRepository<Alarm,String> {
    List<Alarm> findByResolvedIsNullOrderByOpenedDesc();
    List<Alarm> findTop200ByResolvedIsNotNullOrderByResolvedDesc();
}
