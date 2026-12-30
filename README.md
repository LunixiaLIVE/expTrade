# 💱 expTrade

Trade XP with other players. Offer it, ask for it, and answer from a queue window.

Server-side. Works in singleplayer and on servers; players don't need to install it.

**Download:** [Modrinth](https://modrinth.com/project/exptrade) | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/exptrade-multi)

## ✨ Features

- 🎁 **Give or request**: trade levels, raw XP, or all of it.
- 📋 **Trade queue**: a window with every trade waiting for you. Accept or decline with one click.
- 📊 **Preview**: every trade shows both players' XP before and after.
- 🛡️ **Threshold**: set a level that requests can't take you below.
- ⏱️ **Timeouts**: trades expire if nobody answers.
- 💀 **Safe on death**: a player's trades are cancelled when they die or leave.
- 🛠️ **Admin transfers**: move XP between any two players, with a confirm step.

## ⌨️ How to use

- `/exptrade give <player> levels|exp <number>|all` offers XP.
- `/exptrade request <player> levels|exp <number>|all` asks for XP.
- `/exptrade pending` opens your queue. `/exptrade accept|decline [player]` answers from chat.
- `/exptrade cancel [player]` cancels your outgoing trades.
- `/exptrade threshold [levels]` shows or sets your threshold.
- `/exptrade help` lists the commands.
- Admins: `/exptrade admin transfer <from> <to> ...`. `/exptrade config timeout|maxqueue|maxoutgoing|reload` changes the settings.
- Settings are in `config/exptrade.json`.

## 📦 Requirements

- Minecraft 26.4.x, Fabric or NeoForge (one jar).
- Fabric API on Fabric.
- For Minecraft 26.1 to 26.3, use expTrade 1.3.2.

## 🌿 Branches

This `main` branch is docs only. The code for each Minecraft version is on its own branch, with its own `CHANGELOG.md`.

| Branch | Minecraft | Loader | Latest | Changelog |
|:--|:--|:--|:--|:--|
| [`multi_26.4`](https://github.com/LunixiaLIVE/expTrade/tree/multi_26.4) | 26.4, 26.4.1 | Fabric, NeoForge | 1.3.3 | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_26.4/CHANGELOG.md) |
| [`multi_26.1-3`](https://github.com/LunixiaLIVE/expTrade/tree/multi_26.1-3) | 26.1 to 26.3 | Fabric, NeoForge | 1.3.2 | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_26.1-3/CHANGELOG.md) |
| [`multi_1.21.11`](https://github.com/LunixiaLIVE/expTrade/tree/multi_1.21.11) | 1.21.11 | Fabric, NeoForge | 1.3.0 | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_1.21.11/CHANGELOG.md) |
| [`multi_1.21.9`](https://github.com/LunixiaLIVE/expTrade/tree/multi_1.21.9) | 1.21.9 to 1.21.10 | Fabric, NeoForge | 1.3.0 | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_1.21.9/CHANGELOG.md) |
| [`plugin_1.21.11`](https://github.com/LunixiaLIVE/expTrade/tree/plugin_1.21.11) | 1.21.11 | Paper | 1.3.0 |  |
| [`multi_26.2`](https://github.com/LunixiaLIVE/expTrade/tree/multi_26.2) | 26.2.x | Fabric, NeoForge | 1.3.1 (archived) | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_26.2/CHANGELOG.md) |
| [`multi_26.1`](https://github.com/LunixiaLIVE/expTrade/tree/multi_26.1) | 26.1 to 26.1.2 | Fabric, NeoForge | 1.3.1 (archived) | [CHANGELOG](https://github.com/LunixiaLIVE/expTrade/blob/multi_26.1/CHANGELOG.md) |

### 🛠️ Building from source

Needs Java 25.

```bash
git clone -b multi_26.4 https://github.com/LunixiaLIVE/expTrade.git
cd expTrade
sh gradlew build    # Windows: gradlew.bat build
```

The jar is in `build/libs/` and runs on both Fabric and NeoForge.

## 🔗 Links

- [Lunixia's Minecraft QOL Mods](https://github.com/LunixiaLIVE/Lunixia-Minecraft-QOL-Mods): the hub for all my mods
- [Discord](https://discord.gg/J9QnJWDFB3)
- [Issues](https://github.com/LunixiaLIVE/expTrade/issues)

## 📄 License

MIT. See [LICENSE](https://github.com/LunixiaLIVE/expTrade/blob/multi_26.4/LICENSE).
