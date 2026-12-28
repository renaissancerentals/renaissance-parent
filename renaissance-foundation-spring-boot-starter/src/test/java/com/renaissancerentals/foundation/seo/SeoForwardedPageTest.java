package com.renaissancerentals.foundation.seo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.client.RestClient;

/** Runs a real Tomcat: MockMvc does not end the response at a forward, so it cannot see an empty page. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "renaissancerentals.seo.canonical-origin=https://www.example.com",
            "renaissancerentals.seo.site-name=Example",
            "otel.sdk.disabled=true"
        })
class SeoForwardedPageTest {

    @LocalServerPort
    private int port;

    @Test
    void forwardedPageHasBody() {
        var html = RestClient.create("http://localhost:" + port)
                .get()
                .uri("/")
                .retrieve()
                .body(String.class);

        assertThat(html).contains("id=\"root\"");
    }

    @Configuration
    @EnableAutoConfiguration
    @Import(PageController.class)
    static class TestApplication {}

    @Controller
    static class PageController {

        @GetMapping("/")
        String root() {
            return "forward:/shell";
        }

        @GetMapping(path = "/shell", produces = MediaType.TEXT_HTML_VALUE)
        @ResponseBody
        String shell() {
            return "<html><head><title>x</title></head><body><div id=\"root\"></div></body></html>";
        }
    }
}
