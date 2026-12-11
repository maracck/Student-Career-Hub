package com.example.studentcareerhub.util;

import android.net.Uri;

import com.example.studentcareerhub.BuildConfig;

import org.osmdroid.tileprovider.tilesource.ITileSource;
import org.osmdroid.tileprovider.tilesource.XYTileSource;

/**
 * Shared OSMDroid tile source using CARTO Voyager raster tiles with the configured API key.
 */
public final class MapTileHelper {

    private MapTileHelper() {}

    public static ITileSource getDefaultTileSource() {
        final String apiKey = BuildConfig.CARTO_API_KEY != null
                ? BuildConfig.CARTO_API_KEY.trim()
                : "";
        return new XYTileSource(
                "CartoVoyagerKeyed",
                0,
                19,
                256,
                ".png",
                new String[]{
                        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://c.basemaps.cartocdn.com/rastertiles/voyager/"
                },
                "© OpenStreetMap contributors, © CARTO"
        ) {
            @Override
            public String getTileURLString(long pMapTileIndex) {
                String baseTileUrl = super.getTileURLString(pMapTileIndex);
                if (apiKey.isEmpty()) {
                    return baseTileUrl;
                }
                return baseTileUrl + "?key=" + Uri.encode(apiKey);
            }
        };
    }
}
