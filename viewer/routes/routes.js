// Sailing routes: every passage drawn as a faint glowing line over dimmed satellite imagery,
// so busy routes build up into bright lanes. A globe when zoomed out; flattens as you zoom in.

const NFL_STYLE = 'mapbox://styles/mapbox/satellite-streets-v12';
const NFL_MONTHS = ['All months', 'January', 'February', 'March', 'April', 'May', 'June', 'July', 'August',
    'September', 'October', 'November', 'December'];
// served at /routes (with or without a trailing slash)
const NFL_BASE = location.origin + '/routes/';

// labels shown on the map: country names always, city and town names only once zoomed in.
// Mapbox splits places between these two layers by importance *at each zoom* (the "minor" layer holds everything
// not in "major" at that zoom, e.g. Washington at zoom 5), so both need to start at a similar zoom.
const NFL_LABEL_MIN_ZOOM = {
    'country-label': 0,
    'settlement-major-label': 4,
    'settlement-minor-label': 5
};

function nflLimitLabels(map) {
    map.getStyle().layers
        .filter(layer => layer.type === 'symbol')
        .forEach(layer => {
            const minZoom = NFL_LABEL_MIN_ZOOM[layer.id];
            if (minZoom === undefined) {
                map.setLayoutProperty(layer.id, 'visibility', 'none');
            } else {
                map.setLayerZoomRange(layer.id, Math.max(minZoom, layer.minzoom || 0), layer.maxzoom || 24);
            }
        });
}

// roads on land are a similar colour to the tracks, so fade them right back
const NFL_ROAD_OPACITY = 0.15;

function nflFadeRoads(map) {
    map.getStyle().layers
        .filter(layer => layer.type === 'line' && layer['source-layer'] === 'road')
        .forEach(layer => map.setPaintProperty(layer.id, 'line-opacity', NFL_ROAD_OPACITY));
}

// turns the labels kept by nflLimitLabels on or off
function nflShowLabels(map, show) {
    Object.keys(NFL_LABEL_MIN_ZOOM)
        .filter(id => map.getLayer(id))
        .forEach(id => map.setLayoutProperty(id, 'visibility', show ? 'visible' : 'none'));
}

function nflDimSatellite(map) {
    if (map.getLayer('satellite')) {
        map.setPaintProperty('satellite', 'raster-brightness-max', 0.55);
        map.setPaintProperty('satellite', 'raster-saturation', -0.35);
        map.setPaintProperty('satellite', 'raster-contrast', 0.1);
    }
    map.setFog({
        'color': 'rgb(12, 18, 30)',
        'high-color': 'rgb(30, 60, 120)',
        'horizon-blend': 0.03,
        'space-color': 'rgb(5, 8, 16)',
        'star-intensity': 0.5
    });
}

// Line styling. Each pair is [zoomed out, zoomed in]; values blend between zoomLow and zoomHigh.
const NFL_LINE_STYLE = {
    zoomLow: 3,
    zoomHigh: 10,
    glowColor: ['#FF7A2E', '#FF7A2E'],
    glowOpacity: [0.05, 0.05],
    glowWidth: [4, 4],
    glowBlur: [3, 3],
    coreColor: ['#FFE3BD', '#FFE3BD'],
    coreOpacity: [0.12, 0.18],
    coreWidth: [1, 1]
};
// when a single month is shown there are far fewer lines, so they're drawn this much brighter
const NFL_MONTH_BOOST = 2;
// with a month selected, the whole year is shown underneath as faint colourless context
const NFL_CONTEXT_STYLE = {color: '#D9E2EE', opacity: [0.03, 0.06]};
let nflOpacityBoost = 1;

// base line width in pixels at these zooms, multiplied by the width factors above
const NFL_WIDTH_STOPS = [[0, 0.4], [6, 0.6], [10, 1.2], [14, 2.5]];

function nflBlend(style, pair, zoom) {
    const t = Math.max(0, Math.min(1, (zoom - style.zoomLow) / (style.zoomHigh - style.zoomLow)));
    return pair[0] + (pair[1] - pair[0]) * t;
}

function nflByZoom(style, pair) {
    return ['interpolate', ['linear'], ['zoom'], style.zoomLow, pair[0], style.zoomHigh, pair[1]];
}

function nflWidthByZoom(style, factorPair) {
    const expression = ['interpolate', ['exponential', 1.5], ['zoom']];
    NFL_WIDTH_STOPS.forEach(([zoom, base]) => expression.push(zoom, base * nflBlend(style, factorPair, zoom)));
    return expression;
}

function nflBoosted(pair) {
    return pair.map(v => Math.min(v * nflOpacityBoost, 1));
}

function nflApplyLineStyle(map, style) {
    if (map.getLayer('tracks')) {
        map.setPaintProperty('tracks-context', 'line-color', NFL_CONTEXT_STYLE.color);
        map.setPaintProperty('tracks-context', 'line-opacity', nflByZoom(style, NFL_CONTEXT_STYLE.opacity));
        map.setPaintProperty('tracks-context', 'line-width', nflWidthByZoom(style, style.coreWidth));
        map.setPaintProperty('tracks-glow', 'line-color', nflByZoom(style, style.glowColor));
        map.setPaintProperty('tracks-glow', 'line-opacity', nflByZoom(style, nflBoosted(style.glowOpacity)));
        map.setPaintProperty('tracks-glow', 'line-width', nflWidthByZoom(style, style.glowWidth));
        map.setPaintProperty('tracks-glow', 'line-blur', nflWidthByZoom(style, style.glowBlur));
        map.setPaintProperty('tracks', 'line-color', nflByZoom(style, style.coreColor));
        map.setPaintProperty('tracks', 'line-opacity', nflByZoom(style, nflBoosted(style.coreOpacity)));
        map.setPaintProperty('tracks', 'line-width', nflWidthByZoom(style, style.coreWidth));
    }
}

function nflAddTracks(map, meta, style) {
    map.addSource('tracks', {
        type: 'vector',
        tiles: [NFL_BASE + 'data/tiles/{z}/{x}/{y}.pbf?v=' + meta.generatedTime],
        minzoom: meta.minZoom,
        maxzoom: meta.maxZoom
    });
    // the whole year, shown faintly under a selected month
    map.addLayer({
        id: 'tracks-context', type: 'line', source: 'tracks', 'source-layer': 'heat',
        layout: {'line-cap': 'round', 'line-join': 'round', visibility: 'none'}
    });
    // a wide soft glow under a thin core line
    map.addLayer({
        id: 'tracks-glow', type: 'line', source: 'tracks', 'source-layer': 'heat',
        layout: {'line-cap': 'round', 'line-join': 'round'}
    });
    map.addLayer({
        id: 'tracks', type: 'line', source: 'tracks', 'source-layer': 'heat',
        layout: {'line-cap': 'round', 'line-join': 'round'}
    });
    nflApplyLineStyle(map, style);
}

function nflSetMonth(map, style, month) {
    const filter = month === 0 ? null : ['==', ['get', 'm'], month];
    if (map.getLayer('tracks')) {
        ['tracks-glow', 'tracks'].forEach(id => map.setFilter(id, filter));
        map.setLayoutProperty('tracks-context', 'visibility', month === 0 ? 'none' : 'visible');
        nflOpacityBoost = month === 0 ? 1 : NFL_MONTH_BOOST;
        nflApplyLineStyle(map, style);
    }
    document.getElementById('monthLabel').textContent = NFL_MONTHS[month];
}

async function nflStart() {
    const config = window.NFL_ROUTES_CONFIG || {};
    mapboxgl.accessToken = config.mapboxToken;
    const metaResponse = await fetch(NFL_BASE + 'data/meta.json', {cache: 'no-store'});
    const meta = metaResponse.ok ? await metaResponse.json() : null;
    // created after meta.json has loaded, so the style.load handler below can't miss the first style
    const map = new mapboxgl.Map({
        container: 'map',
        style: NFL_STYLE,
        projection: 'globe',
        center: [-35, 24],
        zoom: 2.8
    });
    map.addControl(new mapboxgl.NavigationControl({showCompass: false}), 'bottom-right');
    const style = structuredClone(NFL_LINE_STYLE);

    const slider = document.getElementById('month');
    const labelsCheckbox = document.getElementById('labels');

    map.on('style.load', () => {
        nflDimSatellite(map);
        nflLimitLabels(map);
        nflShowLabels(map, labelsCheckbox.checked);
        nflFadeRoads(map);
        if (meta) {
            nflAddTracks(map, meta, style);
            nflSetMonth(map, style, Number(slider.value));
        }
    });

    slider.addEventListener('input', () => nflSetMonth(map, style, Number(slider.value)));
    labelsCheckbox.addEventListener('change', () => nflShowLabels(map, labelsCheckbox.checked));
}
