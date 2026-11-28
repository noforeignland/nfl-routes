package com.noforeignland.routes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Batch job: reads boat tracks, filters them and builds vector tiles of the track lines, then exits.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class NflRoutesMain {

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(NflRoutesMain.class, args)));
    }
}
