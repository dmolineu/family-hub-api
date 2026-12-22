-- NFL logos were copied from nflverse's Wikipedia thumbnail links when a team was followed.
-- Those links now answer 400, so point followed NFL teams at ESPN's logo CDN, as nflverse's
-- team_logo_espn column does (ESPN spells the Rams LAR and Washington WSH; Carolina uses 500-dark).
UPDATE followed_team
SET logo_url = CASE provider_team_id
    WHEN 'LA'  THEN 'https://a.espncdn.com/i/teamlogos/nfl/500/lar.png'
    WHEN 'WAS' THEN 'https://a.espncdn.com/i/teamlogos/nfl/500/wsh.png'
    WHEN 'CAR' THEN 'https://a.espncdn.com/i/teamlogos/nfl/500-dark/car.png'
    ELSE CONCAT('https://a.espncdn.com/i/teamlogos/nfl/500/', LOWER(provider_team_id), '.png')
END
WHERE league = 'NFL' AND logo_url LIKE 'https://upload.wikimedia.org/%';
