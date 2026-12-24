package com.minzi.common.config;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;

@AutoConfiguration
@ComponentScan(basePackages = {"com.minzi.common.core"})
public class AutoConfig {

}
