# Prerequisites
    - Running Ollama
    - System-Prompt-File (see /docs)
    - Configure Model:
        -  ollama create keyword-extractor -f Keyword-Extractor-Model<x>.md
# Former Studies
- https://arxiv.org/pdf/2504.12915 + Projekt: https://github.com/ISE-FIZKarlsruhe/concept_extraction
- https://i-adopt.github.io/
- https://docs.google.com/document/d/1Dgq-XuQ8M5JgeE4orqV4wp4aP_XzCSxz/edit

# Structure
## Controllers
- KeywordController
  - POST /extract
    - Request:
      - text, terminology(tib, gnd, both), model (see /src/main/resources/application.properties - radar.ollama.models)
        - Text-length max 10000 characters
        - ontology (optional): TIB ontology ids, e.g. ["fair","edam","envo","efo"] (also "envo" or "fair,edam")
          - Only with terminology "tib" (default if terminology is missing) or "both", otherwise 400 Bad Request
          - "tib": only keywords with a match in one of these ontologies are returned (no null values)
          - "both": GND is searched unrestricted, TIB only in these ontologies; per keyword the higher-scoring
            match is returned, or null if there is none
          - Overrides radar.tib.ontologies for this request
        - ontology_collection (optional): TIB ontology collections, e.g. "NFDI4CHEM" (also ["NFDI4CHEM","NFDI4CAT"]
          or "NFDI4CHEM,NFDI4CAT"); case-sensitive, see
          https://api.terminology.tib.eu/api/ontologies/schemavalues?schema=collection
          - Restricts the TIB search to the ontologies of these collections; same terminology rules as "ontology"
          - Only one of "ontology" and "ontology_collection" can be given, otherwise 400 Bad Request
          - Replaces radar.tib.ontologies for this request
        - max_keywords (optional): maximum number of keywords to extract, e.g. 5
          - Must be between 1 and radar.ollama.max-keywords (default 20); if missing or outside that range,
            radar.ollama.max-keywords applies (no error)
          - Can only lower the number: the system prompt also limits the model to 20 keywords, so both
            values must be changed together
      - ```bash
        curl -X POST 'https://llm.radar-service.eu/keyword-extractor/api/keywords/extract' \
          -H 'Content-Type: application/json' \
          --data '{"text":"Turmbau zu Babel","terminology":"both","model":"keyword-extractor"}'
        ```
      - ```bash
        curl -X POST 'https://llm.radar-service.eu/keyword-extractor/api/keywords/extract' \
          -H 'Content-Type: application/json' \
          --data '{"text":"Turmbau zu Babel","terminology":"both","model":"keyword-extractor","max_keywords":5}'
        ```
      - ```bash
        curl -X POST 'https://llm.radar-service.eu/keyword-extractor/api/keywords/extract' \
          -H 'Content-Type: application/json' \
          --data '{"text":"Soil samples ...","terminology":"tib","model":"keyword-extractor","ontology":["fair","edam","envo","efo"]}'
        ```
      - ```bash
        curl -X POST 'https://llm.radar-service.eu/keyword-extractor/api/keywords/extract' \
          -H 'Content-Type: application/json' \
          --data '{"text":"Zeolite catalysts ...","terminology":"tib","model":"keyword-extractor","ontology_collection":"NFDI4CHEM"}'
        ```
    - Response:
      - ```bash
        {
        "Turmbau zu Babel": {
        "iri": "https://d-nb.info/gnd/4143847-4",
        "label": "Turmbau zu Babel",
        "best_term": "Turmbau zu Babel",
        "ontology_name": null,
        "source": "gnd",
        "keyword_scheme": "GND",
        "scheme_uri": "https://d-nb.info/gnd/",
        "classification_code": "4143847-4",
        "match_type": "exact"
        }, ...
        ```
      - match_type: the rule by which the keyword matched the record (highest first, the best match wins)
        - "exact": keyword equals the preferred label
        - "alternativeLabel": keyword equals a synonym/variant name
        - "normalized": keyword equals the preferred label ignoring case, hyphens, whitespace and qualifiers
        - "normalizedAlternativeLabel": keyword equals a synonym/variant name after the same normalization

## Execution
- Get Keywords from Ollama
- Normalize by java.text.Normalizer Unicode-Signs, remove Separators + special Signs
  - This is just done to identify and remove duplicates
- Search each (unnormalized) Keyword by TerminologyService (GndService and/or TibService) and unify Result to NormdataCandidate
- Remove Duplicates delivered by both Services.
  - Prefer GND for German, TIB otherwise

### OllamaService
- ```bash
  curl -X POST https://llm.radar-service.eu/ollama/api/chat \
    -H "Content-Type: application/json" \
    -d '{
      "model": "keyword-extractor",
      "stream": false,
      "think": false,
      "format": {
        "type": "object",
        "properties": {
          "language": { "type": "string" },
          "keywords": { "type": "array", "items": { "type": "string" } }
        },
        "required": ["language", "keywords"]
      },
      "messages": [
        {
          "role": "user",
          "content": "Turmbau zu Babel"
        }
      ]
    }'
  ```

### TibService
- ```
  https://api.terminology.tib.eu/api/search?q=Turmbau&rows=10&fieldList=iri,label,synonym,ontology_name,short_form,type&queryFields=label,synonym
  ```

### GndService
- ```
  https://lobid.org/gnd/search?q=Babel%5C-Mythologie&format=json&size=10&filter=NOT%20type%3AWork
  ```

# Configuration
Adapt System-Prompt:
docs/system-prompt.txt

Download System-Prompt-File and in the Directory where Promptfile is located, then do:

```bash
jq -n --rawfile prompt system-prompt.txt '{
  model: "keyword-extractor",
  from: "qwen3:8b",
  system: $prompt,
  parameters: {
    temperature: 0,
    num_ctx: 16384
  },
  stream: false
}' | curl -X POST \
https://llm.radar-service.eu/ollama/api/create \
-H 'Content-Type: application/json' \
-d @-
```

# Problems
I complained about not finding Institutions. (Also applies to Authors)
Answer:
Die drei Institutionen fehlen, weil der Prompt sie gar nicht vorsieht und an einer Stelle sogar ausschließt. Ich habe nichts geändert.

Gründe im Prompt:
1. Institutionen sind nicht vorgesehen. Aufgezählt werden nur „Gegenstände, Stoffe, Methoden sowie die Personen, Orte, Werke und Epochen“. Körperschaften wie Museen, Hochschulen oder Labore kommen nicht vor, also gibt es sie für das Modell nicht.
2. UCLAB wird ausdrücklich ausgeschlossen: durch „Keine Projektnamen“, „Abkürzungen ausschreiben“ und „Jedes Schlagwort muss für sich allein etwas über das Thema sagen“. Die Fachhochschule Potsdam ist im Text nur Projektinitiator und sagt in diesem Sinn nichts über das Thema.
3. Die 10 Plätze sind voll. Das Modell soll die wichtigsten Begriffe zuerst nennen und füllt alle Plätze mit Themenbegriffen wie Kleidung, Kostüm und Tracht. Selbst eine nachrangig eingestufte Institution bleibt außen vor.

Bibliothekarisch ist das teilweise sogar Absicht. In der Sacherschließung ist eine Körperschaft nur Schlagwort, wenn es um sie geht.
- Das Germanische Nationalmuseum besitzt die Textilsammlung, die untersucht wird. Es wäre als Schlagwort vertretbar.
- UCLAB und FH Potsdam haben den Datensatz erstellt. Sie gehören in die Metadaten zu Beteiligten und Affiliation, nicht in die Schlagwörter.
- Auch das Gold für diesen Datensatz enthält keine Institution: 3D, Kunstgeschichte, Kleiderforschung, Photogrammetrie.

