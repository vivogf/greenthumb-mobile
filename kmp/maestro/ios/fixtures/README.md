# Photo fixtures

Generated locally with ImageIO by `make-fixtures.swift` (no photos from the internet, no real location):

| File | Stored pixels | EXIF orientation | Upright picture | Metadata |
|---|---|---|---|---|
| `f-heic.heic` (F-HEIC) | 1200×900 | 1 | 1200×900, green with a white block | `{GPS}` 55.7558 N, 37.6173 E |
| `f-jpeg-p.jpg` (F-JPEG-P) | 1200×900 | 6 (rotate 90° clockwise) | 900×1200, orange | `{GPS}` 55.7558 N, 37.6173 E |

Regenerate: `swift kmp/maestro/ios/fixtures/make-fixtures.swift kmp/maestro/ios/fixtures`.

Check the metadata with an ImageIO property dump (Spotlight `mdls` does not index this folder):

```swift
// swift dump.swift f-heic.heic f-jpeg-p.jpg
import Foundation
import ImageIO
for p in CommandLine.arguments.dropFirst() {
    let src = CGImageSourceCreateWithURL(URL(fileURLWithPath: p) as CFURL, nil)!
    let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as! [String: Any]
    print(p, props["PixelWidth"]!, props["PixelHeight"]!, props["Orientation"] ?? 1, props["{GPS}"] ?? "no GPS")
}
```

Put them in the simulator's Photos with `xcrun simctl addmedia <UDID> f-jpeg-p.jpg f-heic.heic`.
The iOS unit tests (`ImagePipelineIosTest`) build the same images in memory, so they do not read these files.

## Real photos (Wikimedia Commons)

Downloaded for the AI flows (species identification and diagnosis need a real picture). These keep their EXIF as published.

| File | Picture | Source | Author | Licence |
|---|---|---|---|---|
| `f-plant.jpg` (F-PLANT) | Monstera deliciosa (Swiss cheese plant) with a «MONSTERA» label, 1280×853 | https://commons.wikimedia.org/wiki/File:Swiss_Cheese_Plant_(Monstera_deliciosa)_(2858303740).jpg | Cliff from Arlington, Virginia, USA | CC BY 2.0, https://creativecommons.org/licenses/by/2.0 |
| `f-leaf.jpg` (F-LEAF) | Tomato leaves with Septoria leaf spot, 1280×720 (Commons 1280 px thumbnail) | https://commons.wikimedia.org/wiki/File:Tomato_septoria_leaf_spot_3007.jpg | Wolan268 | CC0 1.0, https://creativecommons.org/publicdomain/zero/1.0/ |

Put them in the simulator's Photos with `xcrun simctl addmedia <UDID> f-plant.jpg f-leaf.jpg`.
