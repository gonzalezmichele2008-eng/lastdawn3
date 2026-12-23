# Ultima Alba — Paper 26.3

Plugin Java per Paper 26.3, compilato con Java 25.

## Build

```bash
mvn clean package
```

Il JAR viene generato in `target/ultima-alba-2.0.0.jar`. È disponibile anche la GitHub Action in `.github/workflows/build.yml`.

## Installazione

1. Copiare il JAR in `plugins/`.
2. Avviare Paper 26.3.
3. Usare `/apo base` per posizionare il generatore e `/apo start` per iniziare.

Le strutture delle dimensioni e delle missioni sono incluse in `Strutture.java`.

## Pacchetti grafici
- `resource-pack/`: icone originali e modelli item per gli oggetti Ultima Alba.
- `shaderpack/`: preset horror sperimentale per Iris/OptiFine con foschia, contrasto, vignettatura e bloom leggero. La compatibilità shader va verificata sulla build client 26.3.

## Note di gameplay
È stato aggiunto un recupero anti-stallo per i mob tracciati: se rimangono praticamente fermi per 25 aggiornamenti, vengono riposizionati sul perimetro e riprendono l'inseguimento. I bersagli vengono rivalutati per mantenere la priorità sui giocatori.
