package com.kheloyaar.battle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class BattleApplication {
    public static void main(String[] args) { SpringApplication.run(BattleApplication.class, args); }
}
