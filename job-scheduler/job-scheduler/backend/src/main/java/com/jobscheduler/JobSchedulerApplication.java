package com.jobscheduler;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Distributed Job Scheduler Application.
 *
 * <p>Run modes (via Spring profiles):</p>
 * <ul>
 *   <li><b>default / local</b> – API server + embedded worker (for development)</li>
 *   <li><b>worker</b> – Worker-only process. Start multiple instances with different
 *       {@code scheduler.worker-name} values to form a cluster:
 *       <pre>java -jar app.jar --spring.profiles.active=worker --scheduler.worker-name=worker-2 --server.port=8082</pre>
 *   </li>
 * </ul>
 */
@SpringBootApplication
@EnableScheduling
public class JobSchedulerApplication {
    public static void main(String[] args) {
        SpringApplication.run(JobSchedulerApplication.class, args);
    }
}
