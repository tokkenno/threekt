# Module threekt-serializers-json

`JsonSerializer` implements the core `Serializer` interface for JSON with `kotlinx-serialization-json`. It
translates the tree of `SerializedNode`s that engine objects return from `serialize()` to JSON text or UTF-8
bytes, and parses them back into a tree for `deserialize()`, without code for each engine class. Each format
serializer is its own module, so applications include only the formats they use.

npm: `threekt/serializers-json`. Gradle: `:engine:serializers:json`.
