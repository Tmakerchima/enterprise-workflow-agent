package com.ewa;

import com.ewa.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class WorkflowAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkflowAgentApplication.class, args);
    }
}
