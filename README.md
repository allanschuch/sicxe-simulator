# Simulador SIC/XE

Este projeto é um simulador didático do computador hipotético SIC/XE, desenvolvido em Java para a disciplina de Programação de Sistemas do curso de Ciência da Computação da Universidade Federal de Pelotas (UFPel). O sistema foi projetado com base na arquitetura descrita no livro "System Software: An Introduction to Systems Programming" de Leland L. Beck.

## Integrantes do Grupo
* Allan Nornberg Schuch
* Henrique Betemps Barbosa
* João Vitor Fonseca Ceppo
* Lemoel da Silva Costa
* Raiza Coelho Rosa
* Samuel Oreques de Araújo

## Pré-requisitos
Para compilar e executar este simulador, a sua máquina deve possuir:
* **Java Development Kit (JDK) 21**
* **Apache Maven**

## Instalação Rápida (Scripts Inteligentes)
Para facilitar a configuração do ambiente, utilize os scripts fornecidos na pasta `setup-scripts`. Eles verificam automaticamente se as ferramentas já estão instaladas; caso contrário, realizam o download e a configuração no sistema operacional.

**No Windows:**
Abra um terminal (PowerShell ou CMD) **como Administrador**, navegue até a raiz do projeto e execute o script:
```cmd
.\setup-scripts\setup.bat
```

**No Linux (Debian/Ubuntu):**
```bash
chmod +x setup-scripts/setup.sh
./setup-scripts/setup.sh
```

## 🛠️ Como Compilar e Executar
O projeto utiliza o Apache Maven para a gestão de dependências e automação do ciclo de vida (*build*, *test*, *run*). Utilize os seguintes comandos no terminal, executados a partir da **raiz do repositório**:

* **Para compilar o projeto inteiro:** 
  ```bash
  mvn clean compile
  ```
* **Para executar a Interface Gráfica:** 
  ```bash
  mvn clean compile exec:java
  ```
* **Para executar a bateria de testes automatizados (JUnit 5):** 
  ```bash
  mvn clean test
  ```

## Montador (Segunda Etapa)

O projeto também inclui um montador SIC/XE de duas passagens, integrado à máquina virtual. Na aba **Montador**, abra ou edite um `.asm`, clique em **Montar** e depois em **Carregar na VM**. Os exemplos estão em `test-programs/loop.asm`, `addressing.asm` e `literals.asm`.

O resumo do funcionamento, das estruturas e dos comandos do montador está ao final da [documentação do sistema](docs/DOCUMENTATION.md#8-montador-e-carregador-segunda-etapa).

## Processador de Macros (Terceira Etapa)

Antes de montar, o fonte passa pelo processador de macros (uma passagem, com definições e chamadas aninhadas). O fonte expandido é gravado em `MASMAPRG.ASM` e só então montado. Na interface, use **Montar** normalmente; pelo terminal: `java -cp target/classes assembler.AssemblerCli test-programs/macros.asm`. Exemplo em `test-programs/macros.asm`; detalhes na [seção 9 da documentação](docs/DOCUMENTATION.md#9-processador-de-macros-terceira-etapa).

## Ligador e Carregador (Quarta Etapa)

O ligador SIC/XE combina módulos objeto H/D/R/T/M/E, resolve símbolos externos e oferece dois modos: **ligador-relocador**, que carrega o programa no endereço escolhido, e **somente ligador**, que salva um objeto ligado para relocação e carga posteriores. A interface está na aba **Montador**, nos botões **Ligar objetos** e **Carregar objeto relocável**. O fluxo, as classes e os testes manuais estão descritos na [seção 10 da documentação](docs/DOCUMENTATION.md#10-ligador-e-carregador-quarta-etapa).


