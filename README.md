# Blockbench Mobile

> **Unofficial project.** This is not an official Blockbench version and is
> not made by the Blockbench team. It is a community Android wrapper around
> the official Blockbench web build. Sharing was discussed with Jannis
> (Blockbench author) on 2026-12-14: it is fine to share as long as it is
> clear this is not official. The team is considering an official Android
> version, with no immediate plans.
>
> **Projeto não oficial.** Esta não é uma versão oficial do Blockbench e
> não é feita pela equipe do Blockbench. É um empacotamento Android da
> comunidade em volta da build web oficial.

APK Android com a build web oficial do Blockbench 5.2.4 embutida nos assets,
servida localmente em https://blockbench.local/ via interceptação do WebView.
Funciona offline de verdade: os arquivos moram no APK/dados do app, não no
cache do Chrome (o problema do PWA).

Projeto pessoal de zShelbyTheONEz, feito para modelar no celular (Moto G30)
sem depender de internet nem de cache de navegador.

## Baixar

APK pronto na página de [Releases](https://github.com/zShelbyTheOne/blockbench-mobile/releases):
baixe `Blockbench-Mobile.apk`, abra no celular e permita instalar de fonte
desconhecida (é APK fora da Play Store). Para atualizar, instale por cima,
sem desinstalar.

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
- Atualização automática direto da build web oficial
  (web.blockbench.net), sem GitHub e sem Cloudflare próprios: ao abrir, o
  app lê a lista de arquivos do service worker oficial; se mudou, baixa os
  arquivos novos para os dados do app e usa na próxima abertura. Sem
  internet, a versão embutida/ativa continua funcionando offline.

## Build

`./build-apk.sh` espera JDK 17 e Android SDK (platform 34, build-tools)
locais em `./jdk` e `./android-sdk`, fora do repositório. A assinatura usa
um `debug.keystore` local, também fora do repositório: guarde a sua chave,
porque APK futuro precisa da mesma assinatura para instalar por cima sem
perder dados.

## Licença

A camada mobile deste projeto (WebView, persistência, recentes, atualização)
é open source sob a Licença Apache 2.0. Veja `LICENSE`.

O Blockbench em si, de JannisX11 e contribuidores, é licenciado sob
GPL-3.0-or-later; a build web oficial empacotada aqui continua sob essa
licença e não é relicenciada. Veja `LICENSE-BLOCKBENCH`. Quem distribuir o
APK precisa respeitar a GPL do Blockbench.
