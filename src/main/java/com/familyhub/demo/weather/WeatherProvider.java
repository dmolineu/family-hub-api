package com.familyhub.demo.weather;

import java.util.Optional;

/** The one seam to the outside weather service; tests swap in a fake. */
public interface WeatherProvider {
    /** Resolves free text such as "San Diego" or "92101" to a place, empty when unknown. */
    Optional<GeoLocation> geocode(String query);

    /** Current conditions plus the next few days for a point, in the given IANA zone. */
    Forecast forecast(double latitude, double longitude, String timezone);

    /**
     * The Weather screen's forecast for a point: conditions now, the next 24 hours and the
     * next days, in the place's own time zone (the provider works it out).
     */
    DetailedForecast detailedForecast(double latitude, double longitude);
}
