package com.familyhub.demo.weather;

/** A named point to forecast: the family's default or one of its saved places. */
public record WeatherPlacePoint(String name, double latitude, double longitude) {
}
