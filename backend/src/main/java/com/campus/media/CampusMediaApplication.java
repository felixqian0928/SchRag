package com.campus.media;

import com.campus.media.config.AppProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@MapperScan("com.campus.media.mapper")
public class CampusMediaApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusMediaApplication.class, args);
    }
}
