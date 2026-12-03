/*
 *    Copyright 2009-2026 SiteMesh authors.
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */
package org.sitemesh.examples.webflux;

import java.time.Duration;
import java.util.Date;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import reactor.core.publisher.Mono;

/**
 * Pages rendered by Thymeleaf and FreeMarker on WebFlux, all decorated by SiteMesh.
 */
@Controller
public class GreetingController {

    /**
     * @return a redirect to the Thymeleaf greeting
     */
    @GetMapping("/")
    public String home() {
        return "redirect:/greeting/th";
    }

    /**
     * Renders the greeting with Thymeleaf ("th") or FreeMarker ("ftl"). The
     * model attributes are also available to the decorator template.
     *
     * @param type "ftl" for the FreeMarker template, anything else for Thymeleaf
     * @param name who to greet
     * @param model the view model
     * @return the view name
     */
    @GetMapping("/greeting/{type}")
    public String greeting(@PathVariable String type,
                           @RequestParam(name = "name", defaultValue = "World") String name,
                           Model model) {
        model.addAttribute("name", name);
        // A reactive model attribute: the view subscribes to it when it renders, and
        // SiteMesh shares that one result with the decorator, which renders later.
        model.addAttribute("date", Mono.delay(Duration.ofMillis(10)).map(tick -> new Date().toString()));
        return type.equals("ftl") ? "freemarker/greeting" : "greeting";
    }

    /**
     * A page that picks a static decorator with a meta tag.
     *
     * @return the view name
     */
    @GetMapping("/plain")
    public String plain() {
        return "plain";
    }

    /**
     * Always fails, to show that the error page is decorated too.
     *
     * @return never returns normally
     */
    @GetMapping("/greetingError")
    public Mono<String> greetingError() {
        return Mono.error(new IllegalStateException("Whoops"));
    }

    /**
     * JSON is written by a message writer, not a view, and is never decorated.
     *
     * @return a JSON body
     */
    @GetMapping("/greeting/json")
    @ResponseBody
    public Map<String, Object> greetingJson() {
        return Map.of("decorated", false);
    }
}
