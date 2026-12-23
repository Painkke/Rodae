# Rodaê (beta)

Assistente de viagem de moto para Android, em pixel art. Planeja a viagem, acompanha a estrada e cuida da moto.

## O que ele faz

- **Garagem (tela inicial):** a moto no meio, o mapa do estado na parede com a próxima viagem riscada e, em volta, os objetos que abrem cada parte do app. A prateleira enche com as medalhas e as fotos do diário vão para a parede
- **Mapa:** o Amapá inteiro em pixel, com os municípios já visitados acesos; busca de destino e de postos, oficinas, borracharias e pousadas por perto (mapa de ruas)
- **Plano de viagem:** paradas para abastecer, pausas, onde dormir, estrada de terra, chuva na hora em que você passa, tanque ao chegar em cada posto e apoio perto da rota. Fica salvo no celular
- **Em viagem:** grava o percurso, mostra a moto andando no mapa e qual é a próxima parada
- **Abastecer:** lê a bomba e o painel pela foto e calcula consumo, custo por km e autonomia
- **Revisão:** o que falta para cada troca, com aviso antes de vencer
- **Conquistas, passaporte de cidades, desafios com selfie, diário, vídeo da viagem e retrospectiva do ano**

Tudo fica salvo no próprio celular, sem login.

## Como baixar o APK

Cada envio para a branch `main` gera o APK no GitHub Actions: aba **Actions** → execução mais recente → **Artifacts** → `Rodae-apk`.

A ação **Fotos das telas** abre o app num celular virtual e fotografa cada tela, no modo claro e no noturno.

## Artes

- `arte/garagem/gera_cenas.py` desenha os fundos da garagem e da oficina
- `arte/mapa/gera_dados.py` gera os dados do mapa em pixel
- Motos e medalhas feitas no SpriteCook (`arte/spritecook-assets.json`)

## Créditos

Limites dos municípios: IBGE. Costa, rios e estradas do mapa em pixel: Natural Earth. Mapa de ruas, lugares e rotas: colaboradores do OpenStreetMap. Previsão do tempo: Open-Meteo.

Fontes Barlow e Pixelify Sans, sob a licença SIL Open Font License (`FONT-OFL.txt` e `arte/OFL-Barlow.txt`).
