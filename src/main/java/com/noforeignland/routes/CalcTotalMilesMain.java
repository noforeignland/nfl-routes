package com.noforeignland.routes;

import org.springframework.boot.SpringApplication;

import java.util.Map;

/**
 * Logs the total nautical miles sailed by all boats (see DistanceJob), then exits. Builds no tiles.
 */
public class CalcTotalMilesMain {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(NflRoutesMain.class);
        application.setDefaultProperties(Map.of("nfl.routes.task", "distance"));
        System.exit(SpringApplication.exit(application.run(args)));
    }
}
