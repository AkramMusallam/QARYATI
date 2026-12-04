package com.qaryati;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.awt.GraphicsEnvironment;

@SpringBootApplication
public class QaryatiApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(QaryatiApplication.class);
        application.setHeadless(GraphicsEnvironment.isHeadless());
        application.run(args);
    }
}
