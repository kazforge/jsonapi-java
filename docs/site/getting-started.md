---
title: "Install JSON:API for Java with Jackson 3"
description: "Use Java 21+ and Jackson 3 to write an Article record as a JSON:API 1.1 document and read it back."
---

# Install JSON:API for Java with Jackson 3 {#getting-started}

## Add the dependency {#dependency-declarations}

Add `jsonapi-java-jackson3` from
[Maven Central](https://central.sonatype.com/namespace/com.kazforge):

<!-- x-release-please-start-version -->

=== "Gradle Kotlin DSL"

    ```kotlin
    repositories {
        mavenCentral()
    }

    dependencies {
        implementation("com.kazforge:jsonapi-java-jackson3:1.2.0")
    }
    ```

=== "Maven"

    ```xml
    <dependencies>
        <dependency>
            <groupId>com.kazforge</groupId>
            <artifactId>jsonapi-java-jackson3</artifactId>
            <version>1.2.0</version>
        </dependency>
    </dependencies>
    ```

<!-- x-release-please-end -->

### Java and Jackson requirements {#compatibility}

Use **Java 21+**. The dependency includes Jackson 3. If your build manages Jackson versions,
use `jackson-databind` 3.1.7 or a newer compatible 3.x version.
<!-- x-release-please-start-version -->
See the [Jackson 3 support policy](https://github.com/kazforge/jsonapi-java/blob/v1.2.0/jsonapi-java-jackson3/README.md#jackson-support)
and the [public API compatibility guarantee](https://github.com/kazforge/jsonapi-java/blob/v1.2.0/README.md#get-started).
<!-- x-release-please-end -->

## Write an article and read it back {#read-and-write-an-article}

Define the article in `src/main/java/Article.java`:

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;

@JsonApiResource(type = "articles")
public record Article(
    @JsonApiId String id,
    @JsonApiAttribute String title
) {}
```

In the same directory, create `ArticleExample.java`:

```java
import com.kazforge.jsonapi.api.JsonApi;
import com.kazforge.jsonapi.jackson3.JsonApiJackson3;
import tools.jackson.databind.json.JsonMapper;

public class ArticleExample {
    public static void main(String[] args) {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonApi api = JsonApiJackson3.jsonApi(mapper);

        Article article = new Article("1", "Working with JSON:API");
        String json = api.resources().writeOne(article);
        System.out.println(json);

        Article copy = api.resources().readOne(json, Article.class);
        System.out.println(copy.title());
    }
}
```

Reload your Gradle or Maven project in your IDE and run `ArticleExample.main()`.
The example prints this [JSON:API 1.1 document](https://jsonapi.org/format/1.1/#document-top-level):

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    }
  }
}
```

It then prints the title read back from the document: `Working with JSON:API`.

### How the record maps to JSON

`writeOne` puts a single [resource object](https://jsonapi.org/format/1.1/#document-resource-objects)
in `data`. Pass the whole document to `readOne` to get an `Article` back.
Both methods validate the document.

- The strings [`type` and `id`](https://jsonapi.org/format/1.1/#document-resource-object-identification)
  identify the article. `@JsonApiResource` sets `type` to `"articles"`. `@JsonApiId` marks
  the record component that holds the ID, here `"1"`.
- `@JsonApiAttribute` puts `title` under
  [`attributes`](https://jsonapi.org/format/1.1/#document-resource-object-attributes).
  Annotate each property you want to expose as an attribute.

Set the article's ID before calling `writeOne`. `readOne` also requires an ID.
For a [create request](https://jsonapi.org/format/1.1/#crud-creating) without an ID, use
[`writeCreateDocument`](resources.md#author-a-create-document) or
[`readCreate`](resources.md#read-an-incoming-create-request).

## Reuse your Jackson mapper {#configure-a-runtime}

If you already have a Jackson 3 `JsonMapper`, pass it to `JsonApiJackson3.jsonApi(mapper)`
in the [example above](#read-and-write-an-article). [Configure Jackson](configuration.md)
before creating `api` so the example uses your property names and value conversions.
The factory leaves your mapper unchanged. Create `api` once and reuse it across threads.

## What the dependency includes {#choose-an-artifact}

`jsonapi-java-jackson3` includes the API, annotations, and core document model.
Add `jsonapi-java-query` separately for [query parsing](query-and-representation.md).
Use the same version for all `jsonapi-java-*` artifacts.

## API reference and next steps

In [Resources](resources.md), you'll read a `POST /articles` request, assign the new article an ID
and add an author.
For direct access to the document model, see
[Relationships and documents](relationships-and-documents.md#ordinary-or-advanced).

<!-- x-release-please-start-version -->
The [API Reference](api-reference.md) links rendered Javadoc for the **1.2.0** release, including
[`JsonApi`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/api/JsonApi.html)
and [`JsonApiJackson3`](https://www.javadocs.dev/com.kazforge/jsonapi-java-jackson3/1.2.0/com/kazforge/jsonapi/jackson3/JsonApiJackson3.html).
<!-- x-release-please-end -->
