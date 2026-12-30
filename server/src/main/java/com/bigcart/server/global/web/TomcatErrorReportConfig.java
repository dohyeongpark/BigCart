package com.bigcart.server.global.web;

import org.apache.catalina.core.StandardHost;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tomcat 이 Spring 에 넘기지 않고 직접 답하는 오류의 본문을 JSON 으로 바꾼다({@link JsonErrorReportValve}).
 *
 * <p>Host 에 "오류 본문을 쓰는 밸브의 클래스"만 알려 준다. Host 는 시작할 때 그 클래스의 밸브가 없으면 하나 만들어
 * 맨 안쪽(Spring Boot 가 넣는 기본 ErrorReportValve 보다 뒤)에 붙이고, 안쪽 밸브가 먼저 답하므로 기본 HTML 은 나가지 않는다.
 */
@Configuration(proxyBeanMethods = false)
public class TomcatErrorReportConfig {

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> jsonErrorReportValve() {
        return factory -> factory.addContextCustomizers(context -> {
            if (context.getParent() instanceof StandardHost host) {
                host.setErrorReportValveClass(JsonErrorReportValve.class.getName());
            }
        });
    }
}
