---
name: wikipedia-api
description: Rules and requests for finding places, texts and images from Wikipedia. Use when working on nearby search, languages, article text, images, attribution or errors from Wikipedia.
---
# Wikipedia

Base address: `https://{language}.wikipedia.org/w/api.php`, from the settings. `{language}` is the profile's language code.

## Requests

Nearby articles with their details, in one request:

```
action=query&format=json&formatversion=2
&generator=geosearch&ggscoord=<lat>|<lon>&ggsradius=1000&ggslimit=50
&prop=coordinates|description|pageimages|pageprops|info&colimit=50&coprop=type
&piprop=thumbnail&pilimit=50&pithumbsize=640&ppprop=wikibase_item&inprop=url
```

This request was run on 23 December 2026. Real answers are in `core/src/testFixtures/resources/wikipedia`. What they show:

- Details can come in portions. Follow `continue` until it is gone, and merge the pages by `pageid`. Visit counts, which the app no longer asks for, needed up to 5 requests; without them one is enough.
- The English Wikipedia knows few places in small towns abroad. One town had 8 English and 33 German articles. So the language of the country is searched too, see `LocalLanguages.kt`.
- `pageprops.wikibase_item` is the same for a place in every language.
- Articles about a whole town, its region or an event there often have exactly the coordinates of the town. In San Sebastian, four articles share one point.
- `type` is often missing, also for the town itself, and some churches are marked `city`. The short `description` is more reliable, see `BroadPlaces.kt`.
- The image can be larger than asked for.
- Cloud addresses get error 429 most of the time, with a `Retry-After` of up to a minute, even with a proper `User-Agent`. Fetch test files slowly and one by one.

- Article text: `prop=extracts&explaintext=1` for one page at a time.
- Image author and licence: `prop=imageinfo&iiprop=extmetadata|url&iiurlwidth=960` with the file name. Every Wikipedia also knows the files of Commons.
- Image of a place whose article has none: `action=wbgetclaims&property=P18&entity=<Wikidata id>` at `www.wikidata.org`. Written from the documentation, not checked with a real answer.
- Image widths: Wikimedia keeps only some ready, for example 250, 500 and 960. An answer for 640 comes back with 960.
- Maps, coats of arms and logos are left out by file type and name, see `Photos.kt`.

## Rules

- Send a `User-Agent` with name, version and contact on every request: `WikAiWalk/<version> (https://github.com/denisimmoos/WikAiWalk)`. Denis chose the repository as the contact. Never use a private email address.
- One request at a time. The one for an image may run next to it, once and without a second try, so that it never holds up the text. On 429 wait for `Retry-After`, or at least 5 seconds. For other errors, wait longer each time.
- Search again only after 300 m of walking or 15 minutes. Save answers and use them first.
- Search the user's language and that of the country. If both have nothing, search English.
- Keep title, address and revision with every text, because each story must link its source. Texts are under CC BY-SA. Images have their own licences.
- Tests never call the real Wikipedia. They use the saved answers.
