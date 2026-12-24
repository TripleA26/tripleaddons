# Privacy

What TripleAddons sends, what our server keeps and how to get rid of it. Last change: December 24, 2026, version 0.66.0.

The mod has no ads and no statistics about how you use it. It never sends your password, your session or your private key. Nothing is sold.

## What our server is

A small server on Cloudflare, run by TripleA26, the author of the mod. Its address is `tripleaddons-looks.tripleaddons.workers.dev`. Like any website, Cloudflare sees the IP address of each request. We use it to limit how many requests each address can make, and only save it in the case described in *Bans*.

Some requests are signed, so nobody can pretend to be you. Those carry your UUID, the time, the public key and certificate Minecraft gives your account, and the signature. The server checks them and doesn't keep them. For about 5 minutes it keeps a code made from the request, so it can't be used twice.

## Your look

The mod asks before sharing it. If you say no, or don't answer, no look is sent.

If you share it, the server keeps:

- The colors and movement of your name. Never the text you write as your name, except for the author of the mod.
- Which cape you wear and its speed.
- Your size.
- When you last changed it.

It is saved under a code made from your UUID. **The list is public**, and anybody who knows your UUID can work out which look is yours. Your size and your own cape are only shown to the others if you have access. While you share, the mod also asks the server every 2 minutes if you have been given access.

**When you stop sharing**, your look is deleted. The code and the time of the change stay, so the mods of the other players know they have to remove it.

Seeing the look of the others, or how TripleA26's name is written, only downloads it. Nothing about you is sent.

### Pictures you use as a cape

A picture of yours is only sent if you have access, you share your look and you press *Send for approval*. It is a copy of up to 256 KB, without the rest of the data of the file.

- **Waiting**: the people who approve the capes, the author and somebody they trust, see it. It is deleted if you stop sharing.
- **Rejected**: the picture is deleted. The server keeps a code of the picture and the decision, and how many of yours were rejected.
- **Approved**: the server keeps it, also when you stop sharing or wear another one. The others only see you with it while you share it, but anybody who has the code of the picture can download it.

### Access

If the author gives you access to a cape or to your size, the server keeps your Minecraft name and what you have. Your name isn't public. What you have is, for anybody who knows your UUID.

## Looking up players

These options ask Hypixel about players through our server, and are on until you turn them off:

- **Player info** and **Party Finder stats**: the UUID of the player you look up. If the player isn't in your lobby, the mod first asks Mojang for the UUID of the name. The server gets their dungeon data from Hypixel: levels, runs, times, secrets, magical power, pets and which of a few main items they have. It keeps it under a code made from their UUID, uses it for 10 minutes, and deletes it with the first lookup after that. It doesn't keep who asked.
- **Secrets of each player**, in the run recap: the UUIDs of the players, when the run starts and when it ends. The answer stays in memory for about 10 seconds and is never saved.

## Bans

Our server bans who tries to attack it. This has nothing to do with Hypixel: you only lose the options that use our server, and playing normally can't cause it.

- **IP address**: when somebody sends a false request in the name of the author or of a person who approves capes. The address is kept for 24 hours, and deleted with the next ban after that. With IPv6 it is the first half of the address.
- **Account**: when an account sends an order that only those people can give. The UUID is kept until the author removes the ban.

Only the author sees the bans and can remove them.

## Other services the mod uses

These get your IP address, like any page you visit, and nothing else about you:

- **Hypixel's public API**: bazaar prices, items and the mayor.
- **api.eliteskyblock.com** and **lb.tricked.pro**: item prices.
- **Mojang**: the UUID of a name, and the pictures of the heads.
- **Discord**: only if you add a webhook. Your drops and the changes of your blacklist go straight to your channel, not through our server.

## What stays on your computer

Your settings, blacklist, runs, profit and pictures are in the `config` folder of the game, in `tripleaddons.json` and the `tripleaddons` folder. Your webhook link is in `tripleaddons/webhook.txt`: don't give that file to anybody.

## Turning it off and deleting

| What | Where |
|---|---|
| Your look | `/ta share`, or *Visual > Other players* |
| Player info | *Party > Player info* |
| Party Finder stats | *Party > Party Finder*, *Stats of each player* |
| Secrets of the run recap | *Loot & runs > Run recap*, *Secrets of each player* |
| TripleA26's name | *Visual > Other players* |

To delete an approved picture, your access or the code that stays when you stop sharing, [open an issue](../../issues) with your Minecraft name. Issues are public, so don't write anything else about you there.
