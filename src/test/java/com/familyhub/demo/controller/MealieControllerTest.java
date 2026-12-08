package com.familyhub.demo.controller;

import com.familyhub.demo.config.SecurityConfig;
import com.familyhub.demo.dto.MealieConfigResponse;
import com.familyhub.demo.dto.MealieRecipeDetailResponse;
import com.familyhub.demo.dto.MealieRecipeResponse;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.mealie.MealieService;
import com.familyhub.demo.security.JwtAuthenticationEntryPoint;
import com.familyhub.demo.security.JwtAuthenticationFilter;
import com.familyhub.demo.security.WithMockFamily;
import com.familyhub.demo.service.FamilyService;
import com.familyhub.demo.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MealieController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class})
@ActiveProfiles("test")
class MealieControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    JwtService jwtService;

    @MockitoBean
    FamilyService familyService;

    @MockitoBean
    MealieService mealieService;

    @Test
    @WithMockFamily
    void configNeverIncludesTheToken() throws Exception {
        given(mealieService.config()).willReturn(new MealieConfigResponse(true, "https://recipes.test",
                "https://recipes.test/g/home/r/"));

        mockMvc.perform(get("/api/mealie/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.webUrl").value("https://recipes.test"))
                .andExpect(jsonPath("$.data.recipeUrlPrefix").value("https://recipes.test/g/home/r/"))
                .andExpect(jsonPath("$.data.apiToken").doesNotExist());
    }

    @Test
    @WithMockFamily
    void searchesRecipes() throws Exception {
        given(mealieService.search("soup")).willReturn(List.of(
                new MealieRecipeResponse("taco-soup", "Taco Soup", "https://recipes.test/g/home/r/taco-soup", null)));

        mockMvc.perform(get("/api/mealie/recipes").param("search", "soup"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("taco-soup"))
                .andExpect(jsonPath("$.data[0].url").value("https://recipes.test/g/home/r/taco-soup"));
    }

    @Test
    @WithMockFamily
    void givesOneRecipesIngredients() throws Exception {
        given(mealieService.recipe("taco-soup")).willReturn(new MealieRecipeDetailResponse(
                "taco-soup", "Taco Soup", "https://recipes.test/g/home/r/taco-soup", null, List.of("1 onion")));

        mockMvc.perform(get("/api/mealie/recipes/taco-soup"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ingredients[0]").value("1 onion"));
    }

    @Test
    @WithMockFamily
    void mealieDownIs503() throws Exception {
        given(mealieService.search("soup")).willThrow(new ServiceUnavailableException("Mealie did not answer."));

        mockMvc.perform(get("/api/mealie/recipes").param("search", "soup"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void needsSignIn() throws Exception {
        mockMvc.perform(get("/api/mealie/config")).andExpect(status().isUnauthorized());
    }
}
