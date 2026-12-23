---
name: wikipedia-api
description: Rules and requests for finding places, visit counts, texts and images from Wikipedia. Use when working on nearby search, ranking input, article text, images, attribution or errors from Wikipedia.
---
# Wikipedia

Base address: `https://{language}.wikipedia.org/w/api.php`, from the settings. `{language}` is the profile's language code.

## Requests

Nearby articles with the details for ranking, in one request:

```
action=query&format=json&formatversion=2
&generator=geosearch&ggscoord=<lat>|<lon>&ggsradius=1000&ggslimit=50
&prop=coordinates|pageviews|pageimages|info&colimit=50&pvipdays=30&piprop=thumbnail|name&pithumbsize=640&inprop=url
```

This request has not been run yet. In step 3, run it, save the real answers as test files under `core/src/test/resources`, and correct it here. Expect partial answers: follow `continue` until it is gone, and treat a missing visit count as unknown, not as zero.

- Article text: `prop=extracts&explaintext=1` for one page at a time.
- Image author and licence: `prop=imageinfo&iiprop=extmetadata|url` with the file name.

## Rules

- Send a `User-Agent` with name, version and contact on every request: `WikAiWalk/<version> (<contact>)`. The contact is the one decided in the issue "Decisions needed from Denis". Never use Denis's private email address without a clear yes.
- One request at a time. On 429 wait for `Retry-After`, or at least 5 seconds. For other errors, wait longer each time.
- Search again only after 300 m of walking or 15 minutes. Save answers and use them first.
- If the profile's language has no article nearby, search English and let the AI translate.
- Keep title, address and revision with every text, because each story must link its source. Texts are under CC BY-SA. Images have their own licences.
- Tests never call the real Wikipedia. They use the saved answers.
