# Creator codes

Creator codes belong to the script module **Creator codes** (resource `te_creatorcode`); they appear in the
[Twitch](twitch.md) area once the module is switched on. The module needs Twitch.

The streamer table then has a column with the code and its redemptions, the streamer page a **Creator code**
card, and the overview a **Creator codes** button to the list of all codes. A deleted streamer leaves their code
behind; it then appears in the list without a streamer.

## Redeeming in the game { #redeeming }

A new player can redeem a streamer’s code once in the game with `/creatorcode` (in German also `/codeeinloesen`). The creator
code script only allows that for new players with little playtime, once per player and never with
their own code. Player and creator both get the reward of the tier: money, plus items, vehicles or coins. In
the game the creator sees with `/creatorstats` (also `/creatorstatistik`) how often their code was redeemed.

Everyone with access to the Twitch page can view the codes; only someone with **Manage creator codes** can create,
change and delete them. Codes made in the server console (`creatorcode_add`) show up here as well.

## Create a code { #create-code data-rights="admin canManageCreatorCodes" }

1. Open the streamer’s page. They need a **creator tier** and a **Discord link**: the tier decides the
   reward, and the game pays the creator’s share to the linked Discord account.
2. In the **Creator code** card the Twitch name is already in the field. Adjust it if needed (letters,
   digits and `_` only) and click **Create code**. Upper and lower case do not matter when redeeming.

The code is valid immediately, no restart needed. Every Discord user can have only one code.

## Tier and link belong to the code { #code-links data-rights="admin canManageCreatorCodes" }

- If you change the **creator tier**, the tier of the code changes with it, and with it the reward at the next
  redemption. That is why only someone who may also manage creator codes can change the tier of a streamer
  with a code. The tier can only be removed once the code is deleted.
- If you change the **Discord link**, the code and all still open creator rewards move to the new account.
  The link cannot be removed while the code exists.
- **Rename** keeps the existing redemptions. The panel refuses a name under which an earlier code was already
  redeemed.
- **Delete code**: you type the code to confirm. The redemptions stay: whoever redeemed it cannot redeem a
  second code, and the creator still receives open rewards at their next login.

## The “Creator codes” page { #codes-page }

**Creator codes** in the Twitch overview takes you to all codes:

- **Active codes** with streamer, tier in the game and redemptions (total and last 30 days). If the tier in
  the game differs from the creator tier, **Align tier** appears there.
- **Earlier codes:** deleted codes and how often they were redeemed.
- **Rewards per tier**, separately for the redeeming player and the creator: add, change or remove items,
  vehicles and coins. The money is only shown here: it comes from the price
  catalogue of the resource `te_economy` (keys `event.creatorcode.*`), without it from the config of `te_creatorcode`. Vehicles are delivered parked in the garage that the creator code script specifies.
- The **log** of all changes made in the panel.

!!! warning "Redeeming creates money"
    The game pays every reward anew on every redemption, for the player and for the creator. A change applies
    from the next redemption on; rewards already paid out stay.

## Right { #right }

| Right | Name | Allows |
|---|---|---|
| `canManageCreatorCodes` | Manage creator codes | create, rename and delete creator codes, rewards per tier; redeeming creates money in the game. Whoever has it also sees the Twitch pages |
