# nfl-routes

Builds a map of where boats sail, by month, from `BoatPositionFix` paths.

The job streams every fix that has a path (single positions are ignored), splits each boat's points into track
lines and drops segments that are gaps (> 6 h or > 50 nm), stationary (< 1 kn), spikes (> 20 kn) or that cross
land. Lines are split by month and carry only the month - no boat details. tippecanoe builds vector tiles, which the
viewer draws faintly so busy routes build up into bright lanes.

## Running locally

1. Install tippecanoe: `brew install tippecanoe`
2. Download OpenStreetMap's simplified land polygons and unzip into `data/`:
   https://osmdata.openstreetmap.de/download/simplified-land-polygons-complete-3857.zip
3. Check `viewer/routes/config.js` holds the nfl-routes Mapbox token (URL-restricted to the site's domains, no path - not the app's token)
4. Run `NflRoutesMain` in IntelliJ (working directory = project root, no profiles needed)
5. Serve the viewer: `python3 serve.py` and open http://localhost:8000/routes

Output goes to `viewer/routes/data/`: `tracks.geojsonl` (tippecanoe input), `tiles/{z}/{x}/{y}.pbf` and `meta.json`
(written last, once the tiles are complete).

## Tuning

Filters, zoom range and the land filter are in `src/main/resources/application.yaml` (`nfl.routes.*`).
Line colours and opacity, label zooms and road fading are constants at the top of `viewer/routes/routes.js`.

## Release

1. Refresh the local database from production and run `NflRoutesMain` (tiles go to `viewer/routes/data/`)
2. Bump the version in `pom.xml` and run `mvn deploy`:
   - `package` runs `docker-build.sh`, building `noforeignland/nfl-routes:<version>` (nginx + the page + the tiles
     already built; it stops if the tiles or `config.js` are missing)
   - `deploy` runs `docker-push.sh`, pushing the image
3. Bump the nfl-routes version in nfl-compose and pull it on the server

The image's own nginx (`nginx.conf`) serves the page at `/routes` (no trailing slash) and the page's files under
the `/routes/` prefix - e.g. `/routes/routes.js`, `/routes/panel.css`, `/routes/data/meta.json`,
`/routes/data/tiles/{z}/{x}/{y}.pbf`. The edge nginx proxies both to it: the first block is the page, the second its files.

```nginx
location = /routes {
    set $routes http://nfl-routes:80;
    proxy_pass $routes;
}
location ^~ /routes/ {
    set $routes http://nfl-routes:80;
    proxy_pass $routes;
}
```
