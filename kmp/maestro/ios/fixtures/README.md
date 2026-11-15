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
