package com.jobscheduler.service;

import com.jobscheduler.dto.WorkerDtos.WorkerResponse;
import com.jobscheduler.entity.Worker;
import com.jobscheduler.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkerService {

    private final WorkerRepository workerRepository;

    public List<WorkerResponse> list() {
        return workerRepository.findAll().stream().map(this::toResponse).toList();
    }

    private WorkerResponse toResponse(Worker worker) {
        return new WorkerResponse(
                worker.getId(),
                worker.getName(),
                worker.getStatus(),
                worker.getLastSeen(),
                worker.getCreatedAt()
        );
    }
}
