# KEYS TM

Aplicativo Android de teclado musical, reconstruído em um repositório independente.

## Base técnica
- Kotlin + Android
- Min SDK 26
- Projeto separado do KEYS HBT
- Pipeline de build Android via GitHub Actions

## Direção do produto
- Motor de áudio nativo com validação inicial no Samsung Galaxy S25 Ultra
- Suporte planejado a SoundFonts SF2
- Arquitetura planejada para 8 PARTs e Master
- MIDI USB, efeitos, presets e atualização pelo aplicativo

## Interface em desenvolvimento
- Proposta atual: mixer inicial em paisagem com cinco canais alinhados e controles de volume individuais.
- Esta interface ainda está em validação e não representa a conclusão do motor de áudio ou do suporte a SoundFonts.

## Desenvolvimento
A primeira etapa cria apenas a base Android. O motor de áudio será implementado e testado isoladamente antes da integração de SoundFonts e da interface completa.
