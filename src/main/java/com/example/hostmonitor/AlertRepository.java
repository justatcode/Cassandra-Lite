package com.example.hostmonitor;

import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.stereotype.Repository;
import java.util.UUID;

@Repository
public interface AlertRepository extends CassandraRepository<AlertEntity, UUID> {
}