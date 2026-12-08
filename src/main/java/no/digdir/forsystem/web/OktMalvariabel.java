package no.digdir.forsystem.web;

import org.springframework.context.annotation.Configuration;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

/**
 * Makes {@link Okt} available as {@code ${okt}} in every template, error pages included. A {@code @ModelAttribute}
 * would not reach the pages rendered outside a controller (403, 404), and Thymeleaf refuses {@code ${@okt}} bean
 * calls while rendering those.
 */
@Configuration
class OktMalvariabel {

    OktMalvariabel(ThymeleafViewResolver views, Okt okt) {
        views.addStaticVariable("okt", okt);
    }
}
