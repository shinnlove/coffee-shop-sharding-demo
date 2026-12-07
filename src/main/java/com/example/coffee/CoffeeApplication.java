package com.example.coffee;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.transaction.jta.JtaAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 秒杀订单入口。一次业务写入只命中一个物理数据源，由 Spring 管理 JDBC 本地事务。 */
@EnableScheduling
@MapperScan("com.example.coffee.dao.mapper")
@SpringBootApplication(exclude = JtaAutoConfiguration.class)
public class CoffeeApplication {

    public static void main(String[] args) {
        SpringApplication.run(CoffeeApplication.class, args);
    }
}
