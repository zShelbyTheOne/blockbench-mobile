# Blockbench Mobile

APK Android com a build web oficial do Blockbench 5.2.4 embutida nos assets,
servida localmente em https://blockbench.local/ via interceptação do WebView.
Funciona offline de verdade: os arquivos moram no APK/dados do app, não no
cache do Chrome (o problema do PWA).

Projeto pessoal de zShelbyTheONEz, feito para modelar no celular (Moto G30)
sem depender de internet nem de cache de navegador.

## O que funciona

- Abrir offline, com o Blockbench embutido no APK.
- Importar modelo, textura e plugin pelo seletor de arquivos do Android.
- Exportar/salvar em Downloads, inclusive export de plugin, ZIP, imagem,
  `blob:` e `data:`.
- Persistência de verdade: plugins, temas, configurações, câmera/interface
  e atalhos são espelhados nos dados do app e restaurados ao abrir.
- Projetos recentes na tela inicial, acima do Novo, em plaquinhas com
  miniatura, nome, data e favorito; seta para a página com até 50 recentes.
  Sair sem salvar não perde o projeto; nada abre sozinho, você escolhe.
- Atualização OTA da camada web: ao abrir, checa
  https://blockbench-mobile.zshelbyt1.workers.dev/update.json
  (`{version, zipUrl, sha256}`); se houver versão maior, baixa o zip da
  build web, confere SHA-256, extrai para `files/updates/<versão>` e usa
  na próxima abertura. Sem internet ou sem manifest, a versão embutida
  continua.

## Build

`./build-apk.sh` espera JDK 17 e Android SDK (platform 34, build-tools)
locais em `./jdk` e `./android-sdk`, fora do repositório. A assinatura usa
um `debug.keystore` local, também fora do repositório: guarde a sua chave,
porque APK futuro precisa da mesma assinatura para instalar por cima sem
perder dados.

## Licença

Blockbench é de JannisX11 e contribuidores, licenciado sob GPL-3.0.
Este projeto empacota a build web oficial sem modificar o editor; a camada
mobile (WebView, persistência, recentes, OTA) fica sob a mesma licença.
Veja `LICENSE`.
