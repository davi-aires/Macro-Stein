# Arquitetura

O patch mantém o pacote Macros original e substitui pontos de integração incompatíveis. Não implementa um novo interpretador de macros.

1. `PatchMacros` adapta a captura de teclado e mouse aos buffers do Macros. Essa parte ainda usa as filas do Bridge.
2. `PatchMacrosGfx` substitui as chamadas gráficas antigas por operações de desenho em `Svg7Draw` e `Svg7Graphics`, que usam `Render`, `Mesh` e `Blend.INVERT`. O comando de shaders do motor antigo fica inativo no Vulkan.
3. `Svg7Entry` registra o motor de macros nos eventos públicos do Loader 0.2.0.
4. `Svg7Reflect` mantém os controles adicionais na tela de atalhos. O seletor de itens usa `Render.item`.

Validado com Stein Loader 0.2.0, Bridge 0.1.32 e Vulkan em instâncias isoladas.

O build mantém os recursos do pacote de entrada e atualiza o manifest da adaptação. O teste de interface exercita Controles, Macro Settings, editor, overlay, execução de SET e o seletor de itens.
