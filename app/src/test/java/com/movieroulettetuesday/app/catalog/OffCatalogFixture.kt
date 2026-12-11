package com.movieroulettetuesday.app.catalog

/**
 * The worked example from /workspace/mrt-shared/specs/offcatalog-iylt.md section 7: anchor Horror 2001 with refs to
 * Midsommar (Horror 2005) and Old Laughs (Comedy 1985), plus catalog Bee (same category, genre, decade) and Sea (same
 * category and genre, 1995). Scores: Midsommar 1.3165 > Bee 1.0 > Sea 0.6667 > Old Laughs 0.5.
 */
object OffCatalogFixture {
    const val MIDSOMMAR = 530385
    const val OLD_LAUGHS = 1001
    const val WITCH = 310131

    val json = """
        {"_note":"test","schemaVersion":1,
         "categories":[{"id":"h","name":"Horror","colorHex":"#C1121F","movieIds":["anchor-2001","bee-2003","sea-1995"]}],
         "movies":[
          {"id":"anchor-2001","title":"Anchor","year":2001,"genre":"Horror","categories":["h"],"episodeIds":["Buzzsprout-1"],
           "related":[{"tmdbId":$MIDSOMMAR},{"tmdbId":$OLD_LAUGHS},{"tmdbId":999999}]},
          {"id":"bee-2003","title":"Bee","year":2003,"genre":"Horror","categories":["h"],"episodeIds":["Buzzsprout-2"]},
          {"id":"sea-1995","title":"Sea","year":1995,"genre":"Horror","categories":["h"],"episodeIds":["Buzzsprout-3"]}
         ],
         "offCatalog":{
          "_note":"skipped",
          "tmdb:$MIDSOMMAR":{"tmdbId":$MIDSOMMAR,"title":"Midsommar","year":2005,"genre":"Horror","extra":"ignored"},
          "tmdb:$OLD_LAUGHS":{"tmdbId":$OLD_LAUGHS,"title":"Old Laughs","year":1985,"genre":"Comedy","posterPath":"/old.jpg"}
         }}
    """.trimIndent()
}
