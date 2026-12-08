(() => {
  const canvas = document.getElementById("game");
  const ctx = canvas.getContext("2d");
  const W = canvas.width;
  const H = canvas.height;
  const GROUND_Y = 468;
  const STAGE_LEFT = 58;
  const STAGE_RIGHT = W - 58;

  const audio = window.retroAudio;

  // =========================================================
  // BOJOVNÍCI (6 originálních retro archetypů ve stylu MK1)
  // =========================================================
  const ROSTER = [
    {
      id: "inferno",
      name: "INFERNO",
      title: "Hellfire Ninja",
      suit: "#eab308",
      trim: "#1f1a17",
      skin: "#d8a47f",
      hood: "#eab308",
      mask: "#ca8a04",
      specialKind: "spear",
      specialName: "HELL SPEAR",
      fatalityName: "TOASTY INFERNO",
      speed: 4.5,
      power: 1.05,
    },
    {
      id: "frostbite",
      name: "FROSTBITE",
      title: "Cryo Assassin",
      suit: "#0284c7",
      trim: "#0f172a",
      skin: "#d9b091",
      hood: "#0284c7",
      mask: "#0369a1",
      specialKind: "ice",
      specialName: "ICE BLAST",
      fatalityName: "ABSOLUTE ZERO",
      speed: 4.3,
      power: 1.0,
    },
    {
      id: "tempest",
      name: "TEMPEST",
      title: "Thunder Deity",
      suit: "#e2e8f0",
      trim: "#1d4ed8",
      skin: "#e2b99b",
      hood: "#cbd5e1",
      hat: true,
      specialKind: "lightning",
      specialName: "LIGHTNING BOLT",
      fatalityName: "HIGH VOLTAGE",
      speed: 4.2,
      power: 1.1,
    },
    {
      id: "dragonfist",
      name: "DRAGON FIST",
      title: "Shaolin Champion",
      suit: "#171717",
      trim: "#dc2626",
      skin: "#d79e72",
      headband: "#dc2626",
      bareChest: true,
      specialKind: "fireball",
      specialName: "DRAGON FIRE",
      fatalityName: "DRAGON FURY",
      speed: 4.8,
      power: 0.98,
    },
    {
      id: "valkyrie",
      name: "VALKYRIE",
      title: "Special Forces",
      suit: "#16a34a",
      trim: "#14532d",
      skin: "#eac0a2",
      headband: "#16a34a",
      hair: "#facc15",
      specialKind: "ring",
      specialName: "ENERGY RINGS",
      fatalityName: "SOLAR FLARE",
      speed: 4.9,
      power: 0.95,
    },
    {
      id: "ironclaw",
      name: "IRONCLAW",
      title: "Cyber Mercenary",
      suit: "#d4d4d8",
      trim: "#7f1d1d",
      skin: "#d6a686",
      cyberEye: true,
      bareChest: true,
      specialKind: "knife",
      specialName: "CYBER BLADE",
      fatalityName: "HEARTBREAKER",
      speed: 4.4,
      power: 1.08,
    },
  ];

  const ARENAS = [
    { id: "courtyard", name: "COURTYARD" },
    { id: "pit", name: "THE PIT" },
    { id: "throne", name: "THRONE SANCTUM" },
  ];

  // =========================================================
  // STAV HRY A OVLÁDÁNÍ
  // =========================================================
  let mode = "2P"; // "2P" nebo "CPU"
  let arenaIdx = 0;
  let screen = "SELECT"; // "SELECT", "INTRO", "FIGHT", "FINISH_HIM", "FATALITY", "ROUND_END", "MATCH_END"
  let paused = false;

  let p1Pick = 0;
  let p2Pick = 1;
  let p1Locked = false;
  let p2Locked = false;

  let roundNum = 1;
  let roundTimer = 99;
  let timerAccum = 0;
  let phaseTimer = 0;
  let bannerText = "";
  let bannerSub = "";
  let hitStop = 0;
  let shake = 0;
  let fatalityDark = 0;
  let finishWinner = null;

  const keys = new Set();
  const justPressed = new Set();

  const particles = [];
  const projectiles = [];
  const floatingTexts = [];

  let p1 = null;
  let p2 = null;
  let tick = 0;

  // =========================================================
  // TŘÍDA BOJOVNÍKA
  // =========================================================
  class Fighter {
    constructor(playerNum, def, x, facing) {
      this.playerNum = playerNum;
      this.def = def;
      this.x = x;
      this.y = GROUND_Y;
      this.vx = 0;
      this.vy = 0;
      this.facing = facing;
      this.hp = 100;
      this.displayHp = 100;
      this.wins = 0;
      this.tookDamage = false;

      this.state = "IDLE";
      this.stateTimer = 0;
      this.attack = null;
      this.attackHitDone = false;
      this.specialCooldown = 0;
      this.comboCount = 0;
      this.comboTimer = 0;
      this.animTime = 0;
      this.crouchBlock = false;
    }

    resetForRound(x, facing) {
      this.x = x;
      this.y = GROUND_Y;
      this.vx = 0;
      this.vy = 0;
      this.facing = facing;
      this.hp = 100;
      this.displayHp = 100;
      this.tookDamage = false;
      this.state = "IDLE";
      this.stateTimer = 0;
      this.attack = null;
      this.attackHitDone = false;
      this.specialCooldown = 0;
      this.comboCount = 0;
      this.comboTimer = 0;
      this.crouchBlock = false;
    }

    get onGround() {
      return this.y >= GROUND_Y - 0.5;
    }

    get hurtbox() {
      const crouching = this.state === "CROUCH" || (this.state === "BLOCK" && this.crouchBlock);
      const h = crouching ? 92 : 148;
      return {
        x: this.x - 28,
        y: this.y - h,
        w: 56,
        h,
      };
    }

    startAttack(type) {
      const specs = {
        HP: { name: "HP", startup: 5, active: 6, recovery: 10, dmg: 7, range: 78, yOff: -116, knockX: 5, knockY: 0, heavy: false, low: false },
        LP: { name: "LP", startup: 4, active: 5, recovery: 8, dmg: 5, range: 74, yOff: -92, knockX: 4, knockY: 0, heavy: false, low: false },
        HK: { name: "HK", startup: 7, active: 7, recovery: 13, dmg: 11, range: 92, yOff: -110, knockX: 7.5, knockY: -2, heavy: true, low: false },
        LK: { name: "LK", startup: 6, active: 6, recovery: 10, dmg: 8, range: 86, yOff: -68, knockX: 5.5, knockY: 0, heavy: false, low: false },
        UPPERCUT: { name: "UPPERCUT", startup: 6, active: 8, recovery: 18, dmg: 18, range: 84, yOff: -124, knockX: 8.5, knockY: -15.5, heavy: true, uppercut: true, low: false },
        SWEEP: { name: "SWEEP", startup: 7, active: 8, recovery: 15, dmg: 10, range: 96, yOff: -24, knockX: 4.5, knockY: -7.5, heavy: false, low: true, sweep: true },
        JUMPKICK: { name: "JUMPKICK", startup: 4, active: 14, recovery: 8, dmg: 12, range: 86, yOff: -64, knockX: 8, knockY: -5, heavy: true, low: false },
      };
      const spec = specs[type];
      if (!spec) return;
      this.state = "ATTACK";
      this.attack = { ...spec, frame: 0, total: spec.startup + spec.active + spec.recovery };
      this.attackHitDone = false;
      audio.swing();
    }

    fireSpecial(opponent) {
      if (this.specialCooldown > 0) return;
      this.specialCooldown = 58;
      this.state = "ATTACK";
      this.attack = { name: "SPECIAL", startup: 8, active: 6, recovery: 16, frame: 0, total: 30, noMelee: true };
      this.attackHitDone = true;
      audio.special(this.def.specialKind);

      const speed = this.def.specialKind === "spear" ? 13 : this.def.specialKind === "lightning" ? 14 : 10.5;
      projectiles.push({
        owner: this,
        target: opponent,
        kind: this.def.specialKind,
        x: this.x + this.facing * 42,
        y: this.y - 98,
        vx: this.facing * speed,
        r: 18,
        life: 90,
        originX: this.x + this.facing * 26,
      });

      addFloatingText(this.x, this.y - 165, this.def.specialName + "!", this.def.suit);
    }

    takeHit(dmg, knockX, knockY, opts = {}) {
      const blocked = this.state === "BLOCK" && !(opts.low && !this.crouchBlock) && !opts.unblockable;
      const finalDmg = blocked ? Math.max(1, Math.round(dmg * 0.18)) : Math.round(dmg);
      this.hp = Math.max(0, this.hp - finalDmg);
      this.tookDamage = true;

      if (blocked) {
        this.vx = knockX * 0.45;
        audio.block();
        spawnSparks(this.x - this.facing * 20, this.y - 95, "#93c5fd", 8);
        return false;
      }

      if (opts.freeze) {
        this.state = "FROZEN";
        this.stateTimer = 95;
        this.vx = 0;
        audio.freeze();
        spawnSparks(this.x, this.y - 90, "#7dd3fc", 18);
        addFloatingText(this.x, this.y - 160, "FROZEN!", "#38bdf8");
        return true;
      }

      if (opts.pull) {
        this.state = "DIZZY";
        this.stateTimer = 55;
        this.vx = knockX;
        audio.hit(true);
        spawnBlood(this.x, this.y - 95, 14);
        addFloatingText(this.x, this.y - 165, "GET OVER HERE!", "#facc15");
        return true;
      }

      this.vx = knockX;
      this.vy = knockY;
      this.attack = null;

      if (opts.uppercut) {
        this.state = "KNOCKDOWN";
        this.stateTimer = 46;
        hitStop = 7;
        shake = 14;
        audio.uppercut();
        spawnBlood(this.x, this.y - 110, 26);
        addFloatingText(this.x, this.y - 175, "TOASTY!", "#facc15");
      } else if (opts.sweep || knockY < -5) {
        this.state = "KNOCKDOWN";
        this.stateTimer = 36;
        hitStop = 4;
        shake = 7;
        audio.hit(true);
        spawnBlood(this.x, this.y - 50, 14);
      } else {
        this.state = "HIT";
        this.stateTimer = opts.heavy ? 18 : 12;
        hitStop = opts.heavy ? 5 : 3;
        shake = opts.heavy ? 7 : 3;
        audio.hit(opts.heavy);
        spawnBlood(this.x, this.y - 98, opts.heavy ? 16 : 9);
      }
      return true;
    }
  }

  // =========================================================
  // EFEKTY (částice, krev/jiskry, texty)
  // =========================================================
  function spawnBlood(x, y, count) {
    for (let i = 0; i < count; i++) {
      const ang = Math.random() * Math.PI * 2;
      const spd = 2 + Math.random() * 6.5;
      particles.push({
        x,
        y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 2.5,
        size: 3 + Math.random() * 4,
        color: Math.random() < 0.75 ? "#dc2626" : "#7f1d1d",
        gravity: 0.32,
        life: 26 + Math.random() * 24,
      });
    }
  }

  function spawnSparks(x, y, color, count) {
    for (let i = 0; i < count; i++) {
      const ang = Math.random() * Math.PI * 2;
      const spd = 2 + Math.random() * 5;
      particles.push({
        x,
        y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 1,
        size: 2.5 + Math.random() * 3.5,
        color,
        gravity: 0.08,
        life: 16 + Math.random() * 14,
      });
    }
  }

  function addFloatingText(x, y, text, color = "#facc15") {
    floatingTexts.push({ x, y, text, color, life: 52 });
  }

  // =========================================================
  // MAPOVÁNÍ KLÁVES (P1 + P2)
  // =========================================================
  function getInput(playerNum) {
    if (playerNum === 1) {
      return {
        left: keys.has("KeyA"),
        right: keys.has("KeyD"),
        up: keys.has("KeyW"),
        down: keys.has("KeyS"),
        block: keys.has("KeyE"),
        hp: justPressed.has("KeyF"),
        lp: justPressed.has("KeyG"),
        hk: justPressed.has("KeyH"),
        lk: justPressed.has("KeyV"),
        special: justPressed.has("KeyR"),
      };
    }
    return {
      left: keys.has("ArrowLeft"),
      right: keys.has("ArrowRight"),
      up: keys.has("ArrowUp"),
      down: keys.has("ArrowDown"),
      block: keys.has("KeyU") || keys.has("Numpad2"),
      hp: justPressed.has("KeyJ") || justPressed.has("Numpad4"),
      lp: justPressed.has("KeyK") || justPressed.has("Numpad5"),
      hk: justPressed.has("KeyL") || justPressed.has("Numpad6"),
      lk: justPressed.has("KeyN") || justPressed.has("Numpad1"),
      special: justPressed.has("KeyI") || justPressed.has("Numpad0"),
    };
  }

  // Jednoduchá AI pro volitelný 1P vs CPU režim
  function getCpuInput(cpu, target) {
    const dist = Math.abs(cpu.x - target.x);
    const inp = { left: false, right: false, up: false, down: false, block: false, hp: false, lp: false, hk: false, lk: false, special: false };
    if (screen === "FINISH_HIM") {
      if (dist > 140) {
        if (cpu.x < target.x) inp.right = true;
        else inp.left = true;
      } else if (Math.random() < 0.08) {
        inp.special = true;
      }
      return inp;
    }
    if (target.state === "ATTACK" && dist < 110 && Math.random() < 0.55) {
      inp.block = true;
      return inp;
    }
    if (dist > 260 && cpu.specialCooldown === 0 && Math.random() < 0.025) {
      inp.special = true;
      return inp;
    }
    if (dist > 95) {
      if (cpu.x < target.x) inp.right = true;
      else inp.left = true;
      if (Math.random() < 0.012) inp.up = true;
    } else {
      const r = Math.random();
      if (r < 0.028) inp.hp = true;
      else if (r < 0.05) inp.hk = true;
      else if (r < 0.068) { inp.down = true; inp.hp = true; }
      else if (r < 0.085) inp.lk = true;
      else if (r < 0.14) inp.block = true;
    }
    return inp;
  }

  // =========================================================
  // START ZÁPASU A KOL
  // =========================================================
  function startMatch() {
    p1 = new Fighter(1, ROSTER[p1Pick], 270, 1);
    p2 = new Fighter(2, ROSTER[p2Pick], W - 270, -1);
    roundNum = 1;
    finishWinner = null;
    startRound();
    audio.startMusic();
  }

  function startRound() {
    p1.resetForRound(270, 1);
    p2.resetForRound(W - 270, -1);
    projectiles.length = 0;
    particles.length = 0;
    floatingTexts.length = 0;
    roundTimer = 99;
    timerAccum = 0;
    fatalityDark = 0;
    screen = "INTRO";
    phaseTimer = 115;
    bannerText = `ROUND ${roundNum}`;
    bannerSub = "GET READY";
    audio.gong();
  }

  function triggerFatality(winner, loser) {
    screen = "FATALITY";
    phaseTimer = 155;
    fatalityDark = 1;
    winner.state = "VICTORY";
    loser.state = "DEAD";
    loser.hp = 0;
    bannerText = "FATALITY!";
    bannerSub = `${winner.def.name} — ${winner.def.fatalityName}`;
    shake = 22;
    audio.fatality();
    spawnBlood(loser.x, loser.y - 90, 65);
    spawnSparks(loser.x, loser.y - 90, winner.def.suit, 40);
  }

  function finishRound(winner, loser, byFatality = false) {
    if (!byFatality) {
      winner.wins++;
      winner.state = "VICTORY";
      if (loser.state !== "DEAD") loser.state = "DEAD";
    }
    const flawless = !winner.tookDamage;
    if (winner.wins >= 2) {
      screen = "MATCH_END";
      phaseTimer = 180;
      bannerText = `${winner.def.name} WINS`;
      bannerSub = byFatality
        ? `FATALITY!${flawless ? " · FLAWLESS VICTORY" : ""}`
        : flawless
          ? "FLAWLESS VICTORY!"
          : "ENTER = ODVETA · ESC = VÝBĚR BOJOVNÍKŮ";
    } else {
      screen = "ROUND_END";
      phaseTimer = 130;
      bannerText = `${winner.def.name} WINS`;
      bannerSub = flawless ? "FLAWLESS VICTORY!" : `ROUND ${roundNum} COMPLETE`;
    }
  }

  // =========================================================
  // AKTUALIZACE LOGIKY (60 FPS)
  // =========================================================
  function updateFighter(f, opp, inp) {
    f.animTime++;
    if (f.specialCooldown > 0) f.specialCooldown--;
    if (f.comboTimer > 0) {
      f.comboTimer--;
      if (f.comboTimer === 0) f.comboCount = 0;
    }
    if (f.displayHp > f.hp) {
      f.displayHp = Math.max(f.hp, f.displayHp - 0.8);
    }

    if (f.onGround && !["ATTACK", "HIT", "KNOCKDOWN", "FROZEN", "DEAD", "VICTORY"].includes(f.state)) {
      f.facing = f.x <= opp.x ? 1 : -1;
    }

    if (f.state === "DEAD" || f.state === "VICTORY") {
      f.vx *= 0.8;
      applyPhysics(f);
      return;
    }

    if (f.state === "FROZEN" || f.state === "HIT" || f.state === "KNOCKDOWN" || f.state === "DIZZY") {
      if (f.state === "DIZZY" && screen === "FINISH_HIM") {
        f.vx *= 0.7;
        applyPhysics(f);
        return;
      }
      f.stateTimer--;
      f.vx *= 0.86;
      applyPhysics(f);
      if (f.stateTimer <= 0 && f.onGround) {
        f.state = "IDLE";
      }
      return;
    }

    if (f.state === "ATTACK" && f.attack) {
      f.attack.frame++;
      if (!f.onGround) {
        applyPhysics(f);
      } else {
        f.vx *= 0.75;
        f.x += f.vx;
      }

      if (
        !f.attack.noMelee &&
        !f.attackHitDone &&
        f.attack.frame >= f.attack.startup &&
        f.attack.frame < f.attack.startup + f.attack.active
      ) {
        const reachX = f.x + f.facing * f.attack.range;
        const atkBox = {
          x: Math.min(f.x, reachX) - 10,
          y: f.y + f.attack.yOff - 22,
          w: f.attack.range + 16,
          h: 44,
        };
        if (rectsOverlap(atkBox, opp.hurtbox) && opp.state !== "DEAD") {
          f.attackHitDone = true;
          if (screen === "FINISH_HIM" && opp.state === "DIZZY") {
            if (f.attack.uppercut) {
              triggerFatality(f, opp);
            } else {
              opp.takeHit(10, f.facing * 8, -5, { heavy: true, unblockable: true });
              finishRound(f, opp, false);
            }
            return;
          }
          const landed = opp.takeHit(
            f.attack.dmg * f.def.power,
            f.facing * f.attack.knockX,
            f.attack.knockY,
            {
              heavy: f.attack.heavy,
              low: f.attack.low,
              uppercut: f.attack.uppercut,
              sweep: f.attack.sweep,
            }
          );
          if (landed) {
            f.comboCount++;
            f.comboTimer = 55;
            if (f.comboCount >= 2) {
              addFloatingText(f.x, f.y - 180, `${f.comboCount} HITS!`, "#fbbf24");
            }
          }
        }
      }

      if (f.attack && f.attack.frame >= f.attack.total) {
        f.attack = null;
        f.state = f.onGround ? "IDLE" : "JUMP";
      }
      return;
    }

    if (!f.onGround) {
      if (inp.hk || inp.lk || inp.hp || inp.lp) {
        f.startAttack("JUMPKICK");
      }
      applyPhysics(f);
      if (f.onGround) f.state = "IDLE";
      return;
    }

    if (inp.special) {
      if (screen === "FINISH_HIM" && opp.state === "DIZZY") {
        triggerFatality(f, opp);
        return;
      }
      f.fireSpecial(opp);
      return;
    }

    if (inp.block) {
      f.state = "BLOCK";
      f.crouchBlock = inp.down;
      f.vx = 0;
      return;
    }

    if (inp.hp) {
      if (inp.down) f.startAttack("UPPERCUT");
      else f.startAttack("HP");
      return;
    }
    if (inp.lp) {
      f.startAttack("LP");
      return;
    }
    if (inp.hk) {
      f.startAttack("HK");
      return;
    }
    if (inp.lk) {
      const movingBack = (f.facing === 1 && inp.left) || (f.facing === -1 && inp.right);
      if (movingBack || inp.down) f.startAttack("SWEEP");
      else f.startAttack("LK");
      return;
    }

    if (inp.up) {
      f.vy = -16.8;
      f.vx = inp.left ? -f.def.speed * 1.1 : inp.right ? f.def.speed * 1.1 : 0;
      f.state = "JUMP";
      f.y -= 2;
      return;
    }

    if (inp.down) {
      f.state = "CROUCH";
      f.vx = 0;
      return;
    }

    if (inp.left) {
      f.vx = -f.def.speed;
      f.state = "WALK";
    } else if (inp.right) {
      f.vx = f.def.speed;
      f.state = "WALK";
    } else {
      f.vx = 0;
      f.state = "IDLE";
    }

    applyPhysics(f);
  }

  function applyPhysics(f) {
    f.x += f.vx;
    f.y += f.vy;
    if (f.y < GROUND_Y) {
      f.vy += 0.85;
    } else {
      f.y = GROUND_Y;
      f.vy = 0;
    }
    f.x = Math.max(STAGE_LEFT, Math.min(STAGE_RIGHT, f.x));
  }

  function separateFighters() {
    if (!p1 || !p2) return;
    const minDist = 52;
    const dx = p2.x - p1.x;
    if (Math.abs(dx) < minDist && Math.abs(p1.y - p2.y) < 95) {
      const push = (minDist - Math.abs(dx)) / 2;
      if (dx >= 0) {
        p1.x = Math.max(STAGE_LEFT, p1.x - push);
        p2.x = Math.min(STAGE_RIGHT, p2.x + push);
      } else {
        p1.x = Math.min(STAGE_RIGHT, p1.x + push);
        p2.x = Math.max(STAGE_LEFT, p2.x - push);
      }
    }
  }

  function updateProjectiles() {
    for (let i = projectiles.length - 1; i >= 0; i--) {
      const pr = projectiles[i];
      pr.x += pr.vx;
      pr.life--;
      spawnSparks(pr.x, pr.y, pr.kind === "ice" ? "#38bdf8" : pr.kind === "lightning" ? "#93c5fd" : "#f97316", 1);

      const box = { x: pr.x - pr.r, y: pr.y - pr.r, w: pr.r * 2, h: pr.r * 2 };
      if (pr.target.state !== "DEAD" && rectsOverlap(box, pr.target.hurtbox)) {
        if (pr.kind === "ice") {
          pr.target.takeHit(6, 0, 0, { freeze: true });
        } else if (pr.kind === "spear") {
          const pullDir = pr.owner.x < pr.target.x ? -11 : 11;
          pr.target.takeHit(8, pullDir, 0, { pull: true });
        } else if (pr.kind === "lightning") {
          pr.target.takeHit(13, Math.sign(pr.vx) * 9, -4, { heavy: true });
        } else {
          pr.target.takeHit(11, Math.sign(pr.vx) * 7, -2, { heavy: true });
        }
        projectiles.splice(i, 1);
        continue;
      }

      if (pr.life <= 0 || pr.x < 0 || pr.x > W) {
        projectiles.splice(i, 1);
      }
    }
  }

  function updateEffects() {
    for (let i = particles.length - 1; i >= 0; i--) {
      const pt = particles[i];
      pt.x += pt.vx;
      pt.y += pt.vy;
      pt.vy += pt.gravity;
      if (pt.y > GROUND_Y) {
        pt.y = GROUND_Y;
        pt.vx *= 0.4;
        pt.vy = 0;
      }
      pt.life--;
      if (pt.life <= 0) particles.splice(i, 1);
    }
    for (let i = floatingTexts.length - 1; i >= 0; i--) {
      const ft = floatingTexts[i];
      ft.y -= 0.7;
      ft.life--;
      if (ft.life <= 0) floatingTexts.splice(i, 1);
    }
  }

  function rectsOverlap(a, b) {
    return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y;
  }

  function updateSelectScreen() {
    if (!p1Locked) {
      if (justPressed.has("KeyA")) { p1Pick = (p1Pick + ROSTER.length - 1) % ROSTER.length; audio.select(); }
      if (justPressed.has("KeyD")) { p1Pick = (p1Pick + 1) % ROSTER.length; audio.select(); }
      if (justPressed.has("KeyF") || justPressed.has("KeyR") || justPressed.has("Space")) {
        p1Locked = true;
        audio.confirm();
        if (mode === "CPU") {
          p2Pick = (p1Pick + 1 + Math.floor(Math.random() * (ROSTER.length - 1))) % ROSTER.length;
          p2Locked = true;
        }
      }
    }
    if (mode === "2P" && !p2Locked) {
      if (justPressed.has("ArrowLeft")) { p2Pick = (p2Pick + ROSTER.length - 1) % ROSTER.length; audio.select(); }
      if (justPressed.has("ArrowRight")) { p2Pick = (p2Pick + 1) % ROSTER.length; audio.select(); }
      if (justPressed.has("KeyJ") || justPressed.has("Numpad4") || justPressed.has("Enter")) {
        p2Locked = true;
        audio.confirm();
      }
    }
    if (justPressed.has("Enter") && (p1Locked || mode === "CPU")) {
      p1Locked = true;
      p2Locked = true;
    }
    if (p1Locked && p2Locked) {
      startMatch();
    }
  }

  function update() {
    tick++;
    if (paused) {
      justPressed.clear();
      return;
    }
    if (shake > 0) shake *= 0.82;
    if (shake < 0.4) shake = 0;

    if (screen === "SELECT") {
      updateSelectScreen();
      justPressed.clear();
      return;
    }

    if (hitStop > 0) {
      hitStop--;
      updateEffects();
      justPressed.clear();
      return;
    }

    if (screen === "INTRO") {
      phaseTimer--;
      if (phaseTimer === 42) {
        bannerText = "FIGHT!";
        bannerSub = "";
        audio.confirm();
      }
      if (phaseTimer <= 0) {
        screen = "FIGHT";
        bannerText = "";
        bannerSub = "";
      }
      updateEffects();
      justPressed.clear();
      return;
    }

    if (screen === "FIGHT") {
      timerAccum++;
      if (timerAccum >= 60) {
        timerAccum = 0;
        if (roundTimer > 0) roundTimer--;
      }

      const in1 = getInput(1);
      const in2 = mode === "CPU" ? getCpuInput(p2, p1) : getInput(2);
      updateFighter(p1, p2, in1);
      updateFighter(p2, p1, in2);
      separateFighters();
      updateProjectiles();
      updateEffects();

      if (p1.hp <= 0 || p2.hp <= 0 || roundTimer <= 0) {
        const winner = p1.hp >= p2.hp ? p1 : p2;
        const loser = winner === p1 ? p2 : p1;
        if (winner.wins >= 1 && loser.hp <= 0) {
          screen = "FINISH_HIM";
          finishWinner = winner;
          loser.state = "DIZZY";
          loser.hp = 1;
          phaseTimer = 300;
          bannerText = "FINISH HIM!";
          bannerSub = winner === p1 ? "STISKNI R NEBO S+F PRO FATALITY" : "STISKNI I / Num0 NEBO ↓+J PRO FATALITY";
          audio.finishHim();
        } else {
          finishRound(winner, loser, false);
        }
      }
    } else if (screen === "FINISH_HIM") {
      phaseTimer--;
      const winner = finishWinner;
      const loser = winner === p1 ? p2 : p1;
      const winInput = winner === p1 ? getInput(1) : (mode === "CPU" ? getCpuInput(p2, p1) : getInput(2));
      updateFighter(winner, loser, winInput);
      updateFighter(loser, winner, { left: false, right: false, up: false, down: false, block: false, hp: false, lp: false, hk: false, lk: false, special: false });
      separateFighters();
      updateEffects();

      if (phaseTimer <= 0 && screen === "FINISH_HIM") {
        loser.hp = 0;
        finishRound(winner, loser, false);
      }
    } else if (screen === "FATALITY") {
      phaseTimer--;
      updateEffects();
      if (phaseTimer <= 0) {
        finishWinner.wins++;
        finishRound(finishWinner, finishWinner === p1 ? p2 : p1, true);
      }
    } else if (screen === "ROUND_END") {
      phaseTimer--;
      updateEffects();
      if (phaseTimer <= 0) {
        roundNum++;
        startRound();
      }
    } else if (screen === "MATCH_END") {
      updateEffects();
      if (justPressed.has("Enter")) {
        startMatch();
      }
    }

    justPressed.clear();
  }

  // =========================================================
  // VYKRESLOVÁNÍ ARÉN
  // =========================================================
  function drawArena() {
    const arena = ARENAS[arenaIdx].id;
    if (arena === "courtyard") {
      const sky = ctx.createLinearGradient(0, 0, 0, GROUND_Y);
      sky.addColorStop(0, "#1c1324");
      sky.addColorStop(0.55, "#4a2328");
      sky.addColorStop(1, "#7c3b22");
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, W, GROUND_Y);

      ctx.fillStyle = "#261622";
      ctx.beginPath();
      ctx.moveTo(0, 320);
      ctx.lineTo(170, 210);
      ctx.lineTo(350, 290);
      ctx.lineTo(540, 185);
      ctx.lineTo(740, 285);
      ctx.lineTo(960, 200);
      ctx.lineTo(960, GROUND_Y);
      ctx.lineTo(0, GROUND_Y);
      ctx.fill();

      ctx.fillStyle = "#3a2e28";
      ctx.fillRect(0, 270, W, 198);
      for (let x = 40; x < W; x += 120) {
        ctx.fillStyle = "#201715";
        ctx.fillRect(x, 296, 68, 130);
        const clap = Math.sin(tick * 0.12 + x) > 0 ? -3 : 0;
        ctx.fillStyle = "#5c3b28";
        ctx.fillRect(x + 20, 355 + clap, 28, 45);
        ctx.fillStyle = "#d4a373";
        ctx.beginPath();
        ctx.arc(x + 34, 344 + clap, 10, 0, Math.PI * 2);
        ctx.fill();
      }

      for (const bx of [110, W - 110]) {
        ctx.fillStyle = "#4b382a";
        ctx.fillRect(bx - 16, 360, 32, 80);
        const flicker = Math.sin(tick * 0.35 + bx) * 6;
        ctx.fillStyle = "#f97316";
        ctx.beginPath();
        ctx.arc(bx, 350, 18 + flicker * 0.3, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = "#fde047";
        ctx.beginPath();
        ctx.arc(bx, 353, 10, 0, Math.PI * 2);
        ctx.fill();
      }
    } else if (arena === "pit") {
      const sky = ctx.createLinearGradient(0, 0, 0, H);
      sky.addColorStop(0, "#050712");
      sky.addColorStop(0.6, "#161d36");
      sky.addColorStop(1, "#090b12");
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, W, H);

      ctx.fillStyle = "#f8fafc";
      ctx.beginPath();
      ctx.arc(W * 0.72, 130, 56, 0, Math.PI * 2);
      ctx.fill();
      const cloudX = ((tick * 0.35) % (W + 240)) - 120;
      ctx.fillStyle = "rgba(15, 23, 42, 0.72)";
      ctx.fillRect(cloudX, 115, 190, 24);
      ctx.fillRect((cloudX + 420) % (W + 200) - 100, 150, 150, 18);

      ctx.fillStyle = "#2b2b33";
      ctx.fillRect(0, GROUND_Y - 12, W, 32);
      for (let x = 30; x < W; x += 90) {
        ctx.fillStyle = "#3f3f4a";
        ctx.fillRect(x, GROUND_Y - 36, 18, 28);
      }
    } else {
      const bg = ctx.createLinearGradient(0, 0, 0, GROUND_Y);
      bg.addColorStop(0, "#1c080b");
      bg.addColorStop(1, "#3b1116");
      ctx.fillStyle = bg;
      ctx.fillRect(0, 0, W, GROUND_Y);

      ctx.fillStyle = "#713f12";
      ctx.fillRect(W / 2 - 70, 230, 140, 220);
      ctx.fillStyle = "#b45309";
      ctx.fillRect(W / 2 - 54, 250, 108, 180);
      ctx.fillStyle = "#991b1b";
      ctx.fillRect(W / 2 - 40, 270, 80, 150);

      for (const px of [150, 310, W - 310, W - 150]) {
        ctx.fillStyle = "#29181a";
        ctx.fillRect(px - 22, 110, 44, GROUND_Y - 110);
        ctx.fillStyle = "#fb923c";
        ctx.beginPath();
        ctx.arc(px, 210 + Math.sin(tick * 0.3 + px) * 2, 13, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    const floor = ctx.createLinearGradient(0, GROUND_Y, 0, H);
    floor.addColorStop(0, "#473b32");
    floor.addColorStop(1, "#1c1613");
    ctx.fillStyle = floor;
    ctx.fillRect(0, GROUND_Y, W, H - GROUND_Y);

    ctx.strokeStyle = "rgba(0,0,0,0.45)";
    ctx.lineWidth = 2;
    for (let i = -6; i <= 6; i++) {
      ctx.beginPath();
      ctx.moveTo(W / 2 + i * 75, GROUND_Y);
      ctx.lineTo(W / 2 + i * 130, H);
      ctx.stroke();
    }

    if (fatalityDark > 0) {
      ctx.fillStyle = `rgba(0, 0, 0, ${0.72 * fatalityDark})`;
      ctx.fillRect(0, 0, W, H);
    }
  }

  // =========================================================
  // VYKRESLOVÁNÍ BOJOVNÍKŮ
  // =========================================================
  function drawFighter(f) {
    ctx.save();

    const shadowScale = Math.max(0.4, 1 - (GROUND_Y - f.y) / 260);
    ctx.fillStyle = "rgba(0,0,0,0.48)";
    ctx.beginPath();
    ctx.ellipse(f.x, GROUND_Y + 6, 34 * shadowScale, 10 * shadowScale, 0, 0, Math.PI * 2);
    ctx.fill();

    ctx.translate(f.x, f.y);
    ctx.scale(f.facing, 1);

    const breathe = Math.sin(f.animTime * 0.14) * 3;
    const walkSwing = f.state === "WALK" ? Math.sin(f.animTime * 0.32) * 14 : 0;
    const crouch = f.state === "CROUCH" || (f.state === "BLOCK" && f.crouchBlock);
    const dizzyWobble = f.state === "DIZZY" ? Math.sin(f.animTime * 0.25) * 8 : 0;

    if (f.state === "DEAD") {
      ctx.fillStyle = f.def.suit;
      ctx.fillRect(-58, -22, 90, 20);
      ctx.fillStyle = f.def.skin;
      ctx.beginPath();
      ctx.arc(-66, -12, 13, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
      return;
    }

    const hipY = crouch ? -42 : -68 + breathe * 0.4;
    const shoulderY = crouch ? -80 : -118 + breathe;
    const headY = shoulderY - 22;

    ctx.lineCap = "round";
    const kicking = f.state === "ATTACK" && f.attack && ["HK", "LK", "SWEEP", "JUMPKICK"].includes(f.attack.name);

    drawLimb(-10, hipY, -18 - walkSwing, -6, 13, f.def.trim);
    if (kicking) {
      const kickY = f.attack.name === "HK" ? shoulderY - 6 : f.attack.name === "SWEEP" ? -10 : hipY + 12;
      const kickX = f.attack.name === "SWEEP" ? 68 : 66;
      drawLimb(8, hipY, kickX, kickY, 13, f.def.suit);
      ctx.fillStyle = "#111";
      ctx.beginPath();
      ctx.arc(kickX, kickY, 8, 0, Math.PI * 2);
      ctx.fill();
    } else {
      drawLimb(10, hipY, 18 + walkSwing, -6, 13, f.def.trim);
    }

    ctx.fillStyle = f.def.bareChest ? f.def.skin : f.def.suit;
    ctx.fillRect(-18 + dizzyWobble, shoulderY, 36, hipY - shoulderY + 6);

    if (!f.def.bareChest) {
      ctx.fillStyle = f.def.trim;
      ctx.fillRect(-19 + dizzyWobble, hipY - 8, 38, 10);
      ctx.fillStyle = f.def.suit;
      ctx.beginPath();
      ctx.moveTo(-16 + dizzyWobble, shoulderY);
      ctx.lineTo(0 + dizzyWobble, hipY - 8);
      ctx.lineTo(16 + dizzyWobble, shoulderY);
      ctx.closePath();
      ctx.fill();
    } else {
      ctx.fillStyle = f.def.trim;
      ctx.fillRect(-19 + dizzyWobble, hipY - 9, 38, 10);
    }

    const punching = f.state === "ATTACK" && f.attack && ["HP", "LP", "UPPERCUT", "SPECIAL"].includes(f.attack.name);
    if (f.state === "BLOCK") {
      drawLimb(10, shoulderY + 8, 26, shoulderY + 2, 10, f.def.skin);
      drawLimb(-8, shoulderY + 10, 20, shoulderY + 14, 10, f.def.skin);
    } else if (punching) {
      if (f.attack.name === "UPPERCUT") {
        drawLimb(10, shoulderY + 6, 34, headY - 26, 11, f.def.skin);
      } else {
        const py = f.attack.name === "LP" ? shoulderY + 24 : shoulderY + 4;
        drawLimb(10, shoulderY + 8, 64, py, 10, f.def.skin);
      }
      drawLimb(-10, shoulderY + 8, -22, shoulderY + 28, 10, f.def.skin);
    } else if (f.state === "VICTORY") {
      drawLimb(-12, shoulderY + 6, -24, headY - 24, 10, f.def.skin);
      drawLimb(12, shoulderY + 6, 24, headY - 24, 10, f.def.skin);
    } else {
      drawLimb(-10, shoulderY + 8, -20, shoulderY + 30, 10, f.def.skin);
      drawLimb(10, shoulderY + 8, 28, shoulderY + 16, 10, f.def.skin);
    }

    ctx.fillStyle = f.def.skin;
    ctx.beginPath();
    ctx.arc(dizzyWobble, headY, 15, 0, Math.PI * 2);
    ctx.fill();

    if (f.def.hat) {
      ctx.fillStyle = "#d6c5a3";
      ctx.beginPath();
      ctx.moveTo(-30 + dizzyWobble, headY - 6);
      ctx.lineTo(dizzyWobble, headY - 28);
      ctx.lineTo(30 + dizzyWobble, headY - 6);
      ctx.closePath();
      ctx.fill();
    } else if (f.def.hood) {
      ctx.fillStyle = f.def.hood;
      ctx.beginPath();
      ctx.arc(dizzyWobble, headY - 2, 16, Math.PI, 0);
      ctx.fill();
      if (f.def.mask) {
        ctx.fillStyle = f.def.mask;
        ctx.fillRect(-10 + dizzyWobble, headY, 22, 13);
      }
    } else if (f.def.headband) {
      ctx.fillStyle = f.def.hair || "#111";
      ctx.beginPath();
      ctx.arc(dizzyWobble, headY - 4, 15, Math.PI, 0);
      ctx.fill();
      ctx.fillStyle = f.def.headband;
      ctx.fillRect(-15 + dizzyWobble, headY - 10, 30, 5);
      ctx.beginPath();
      ctx.moveTo(-15 + dizzyWobble, headY - 8);
      ctx.lineTo(-32 + dizzyWobble, headY - 4 + Math.sin(tick * 0.25) * 4);
      ctx.strokeStyle = f.def.headband;
      ctx.lineWidth = 4;
      ctx.stroke();
    }

    ctx.fillStyle = f.def.cyberEye ? "#ef4444" : "#111";
    ctx.fillRect(6 + dizzyWobble, headY - 5, 5, 3);

    if (f.state === "FROZEN") {
      ctx.fillStyle = "rgba(56, 189, 248, 0.45)";
      ctx.strokeStyle = "#e0f2fe";
      ctx.lineWidth = 3;
      ctx.fillRect(-32, -155, 64, 155);
      ctx.strokeRect(-32, -155, 64, 155);
    }

    ctx.restore();
  }

  function drawLimb(x1, y1, x2, y2, width, color) {
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.beginPath();
    ctx.moveTo(x1, y1);
    ctx.lineTo(x2, y2);
    ctx.stroke();
  }

  // =========================================================
  // VYKRESLOVÁNÍ PROJEKTILŮ A HUD
  // =========================================================
  function drawProjectiles() {
    for (const pr of projectiles) {
      if (pr.kind === "spear") {
        ctx.strokeStyle = "#d4d4d8";
        ctx.lineWidth = 3;
        ctx.beginPath();
        ctx.moveTo(pr.originX, pr.y);
        ctx.lineTo(pr.x, pr.y);
        ctx.stroke();
        ctx.fillStyle = "#facc15";
        ctx.beginPath();
        ctx.moveTo(pr.x + Math.sign(pr.vx) * 16, pr.y);
        ctx.lineTo(pr.x - Math.sign(pr.vx) * 10, pr.y - 9);
        ctx.lineTo(pr.x - Math.sign(pr.vx) * 10, pr.y + 9);
        ctx.closePath();
        ctx.fill();
      } else if (pr.kind === "ice") {
        ctx.fillStyle = "#38bdf8";
        ctx.beginPath();
        ctx.arc(pr.x, pr.y, pr.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = "#e0f2fe";
        ctx.beginPath();
        ctx.arc(pr.x, pr.y, pr.r * 0.55, 0, Math.PI * 2);
        ctx.fill();
      } else if (pr.kind === "lightning") {
        ctx.strokeStyle = "#93c5fd";
        ctx.lineWidth = 5;
        ctx.beginPath();
        ctx.moveTo(pr.x - 22, pr.y);
        ctx.lineTo(pr.x - 6, pr.y - 10);
        ctx.lineTo(pr.x + 8, pr.y + 10);
        ctx.lineTo(pr.x + 22, pr.y);
        ctx.stroke();
      } else {
        ctx.fillStyle = pr.kind === "ring" ? "#4ade80" : "#f97316";
        ctx.beginPath();
        ctx.arc(pr.x, pr.y, pr.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = "#fef08a";
        ctx.beginPath();
        ctx.arc(pr.x, pr.y, pr.r * 0.5, 0, Math.PI * 2);
        ctx.fill();
      }
    }
  }

  function drawHUD() {
    const barW = 370;
    const barH = 26;
    const topY = 24;

    drawHealthBar(36, topY, barW, barH, p1, false);
    drawHealthBar(W - 36 - barW, topY, barW, barH, p2, true);

    ctx.fillStyle = "#181012";
    ctx.strokeStyle = "#f0b429";
    ctx.lineWidth = 3;
    ctx.fillRect(W / 2 - 38, topY - 4, 76, 44);
    ctx.strokeRect(W / 2 - 38, topY - 4, 76, 44);
    ctx.fillStyle = roundTimer <= 15 ? "#ef4444" : "#fde047";
    ctx.font = "900 30px 'Courier New', monospace";
    ctx.textAlign = "center";
    ctx.fillText(String(roundTimer).padStart(2, "0"), W / 2, topY + 29);

    if (bannerText) {
      ctx.save();
      ctx.textAlign = "center";
      ctx.font = "900 62px Impact, 'Arial Black', sans-serif";
      const isBlood = bannerText.includes("FATALITY") || bannerText.includes("FINISH");
      ctx.fillStyle = "#000";
      ctx.fillText(bannerText, W / 2 + 4, H / 2 - 16);
      ctx.fillStyle = isBlood ? "#dc2626" : "#facc15";
      ctx.fillText(bannerText, W / 2, H / 2 - 20);
      ctx.strokeStyle = isBlood ? "#fef08a" : "#7f1d1d";
      ctx.lineWidth = 2;
      ctx.strokeText(bannerText, W / 2, H / 2 - 20);

      if (bannerSub) {
        ctx.font = "700 20px 'Trebuchet MS', sans-serif";
        ctx.fillStyle = "#fff";
        ctx.fillText(bannerSub, W / 2, H / 2 + 22);
      }
      ctx.restore();
    }

    if (paused) {
      ctx.fillStyle = "rgba(0,0,0,0.65)";
      ctx.fillRect(0, 0, W, H);
      ctx.fillStyle = "#facc15";
      ctx.font = "900 48px Impact, sans-serif";
      ctx.textAlign = "center";
      ctx.fillText("PAUZA", W / 2, H / 2);
    }
  }

  function drawHealthBar(x, y, w, h, f, rightAligned) {
    ctx.fillStyle = "#7f1d1d";
    ctx.fillRect(x, y, w, h);

    const dispW = (f.displayHp / 100) * w;
    ctx.fillStyle = "#f59e0b";
    if (rightAligned) ctx.fillRect(x + (w - dispW), y, dispW, h);
    else ctx.fillRect(x, y, dispW, h);

    const hpW = (f.hp / 100) * w;
    const grad = ctx.createLinearGradient(0, y, 0, y + h);
    grad.addColorStop(0, "#4ade80");
    grad.addColorStop(1, "#15803d");
    ctx.fillStyle = grad;
    if (rightAligned) ctx.fillRect(x + (w - hpW), y, hpW, h);
    else ctx.fillRect(x, y, hpW, h);

    ctx.strokeStyle = "#f0b429";
    ctx.lineWidth = 3;
    ctx.strokeRect(x, y, w, h);

    ctx.fillStyle = "#fff";
    ctx.font = "900 16px 'Trebuchet MS', sans-serif";
    ctx.textAlign = rightAligned ? "right" : "left";
    ctx.fillText(f.def.name, rightAligned ? x + w - 8 : x + 8, y + 19);

    for (let i = 0; i < 2; i++) {
      const cx = rightAligned ? x + w - 14 - i * 24 : x + 14 + i * 24;
      ctx.beginPath();
      ctx.arc(cx, y + h + 16, 8, 0, Math.PI * 2);
      ctx.fillStyle = i < f.wins ? "#facc15" : "#27272a";
      ctx.fill();
      ctx.strokeStyle = "#92400e";
      ctx.lineWidth = 2;
      ctx.stroke();
    }
  }

  // =========================================================
  // OBRAZOVKA VÝBĚRU BOJOVNÍKŮ
  // =========================================================
  function drawSelectScreen() {
    const bg = ctx.createLinearGradient(0, 0, 0, H);
    bg.addColorStop(0, "#190c14");
    bg.addColorStop(1, "#090609");
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, W, H);

    ctx.textAlign = "center";
    ctx.fillStyle = "#facc15";
    ctx.font = "900 40px Impact, sans-serif";
    ctx.fillText("CHOOSE YOUR FIGHTER", W / 2, 56);

    ctx.fillStyle = "#d6c7b2";
    ctx.font = "700 14px 'Trebuchet MS', sans-serif";
    ctx.fillText(
      mode === "2P"
        ? "HRÁČ 1: A / D + F pro potvrzení   |   HRÁČ 2: ← / → + J (nebo ENTER) pro potvrzení"
        : "HRÁČ 1: A / D + F (nebo ENTER) pro start proti CPU",
      W / 2,
      82
    );

    const cardW = 136;
    const cardH = 160;
    const gap = 16;
    const startX = (W - (ROSTER.length * cardW + (ROSTER.length - 1) * gap)) / 2;
    const cardY = 112;

    ROSTER.forEach((f, idx) => {
      const cx = startX + idx * (cardW + gap);
      ctx.fillStyle = "#1c151b";
      ctx.fillRect(cx, cardY, cardW, cardH);

      ctx.fillStyle = f.suit;
      ctx.fillRect(cx + 34, cardY + 56, 68, 66);
      ctx.fillStyle = f.skin;
      ctx.beginPath();
      ctx.arc(cx + cardW / 2, cardY + 42, 20, 0, Math.PI * 2);
      ctx.fill();
      if (f.hood) {
        ctx.fillStyle = f.hood;
        ctx.beginPath();
        ctx.arc(cx + cardW / 2, cardY + 39, 21, Math.PI, 0);
        ctx.fill();
        if (f.mask) {
          ctx.fillStyle = f.mask;
          ctx.fillRect(cx + cardW / 2 - 14, cardY + 42, 28, 16);
        }
      } else if (f.hat) {
        ctx.fillStyle = "#d6c5a3";
        ctx.beginPath();
        ctx.moveTo(cx + cardW / 2 - 34, cardY + 34);
        ctx.lineTo(cx + cardW / 2, cardY + 12);
        ctx.lineTo(cx + cardW / 2 + 34, cardY + 34);
        ctx.closePath();
        ctx.fill();
      } else if (f.headband) {
        ctx.fillStyle = f.headband;
        ctx.fillRect(cx + cardW / 2 - 20, cardY + 30, 40, 6);
      }

      ctx.fillStyle = "#fff";
      ctx.font = "900 13px 'Trebuchet MS', sans-serif";
      ctx.fillText(f.name, cx + cardW / 2, cardY + 142);
      ctx.fillStyle = "#a8a29e";
      ctx.font = "600 10px 'Trebuchet MS', sans-serif";
      ctx.fillText(f.specialName, cx + cardW / 2, cardY + 155);

      const isP1 = idx === p1Pick;
      const isP2 = idx === p2Pick;
      ctx.lineWidth = 4;
      if (isP1) {
        ctx.strokeStyle = p1Locked ? "#4ade80" : "#facc15";
        ctx.strokeRect(cx + 2, cardY + 2, cardW - 4, cardH - 4);
        ctx.fillStyle = p1Locked ? "#4ade80" : "#facc15";
        ctx.font = "900 14px Impact, sans-serif";
        ctx.fillText(p1Locked ? "P1 READY" : "P1", cx + 28, cardY + 20);
      }
      if (isP2) {
        ctx.strokeStyle = p2Locked ? "#4ade80" : "#38bdf8";
        ctx.strokeRect(cx + 6, cardY + 6, cardW - 12, cardH - 12);
        ctx.fillStyle = p2Locked ? "#4ade80" : "#38bdf8";
        ctx.font = "900 14px Impact, sans-serif";
        ctx.fillText(mode === "CPU" ? "CPU" : (p2Locked ? "P2 READY" : "P2"), cx + cardW - 28, cardY + 20);
      }
    });

    const f1 = ROSTER[p1Pick];
    const f2 = ROSTER[p2Pick];
    ctx.fillStyle = "#161015";
    ctx.strokeStyle = "#6b4c1b";
    ctx.lineWidth = 2;
    ctx.fillRect(60, 305, W - 120, 195);
    ctx.strokeRect(60, 305, W - 120, 195);

    ctx.textAlign = "left";
    ctx.fillStyle = "#facc15";
    ctx.font = "900 28px Impact, sans-serif";
    ctx.fillText(f1.name, 95, 355);
    ctx.fillStyle = "#e5e5e5";
    ctx.font = "600 15px 'Trebuchet MS', sans-serif";
    ctx.fillText(`${f1.title} · Speciál: ${f1.specialName}`, 95, 382);
    ctx.fillStyle = "#fca5a5";
    ctx.fillText(`Fatality: ${f1.fatalityName}`, 95, 408);

    ctx.textAlign = "center";
    ctx.fillStyle = "#dc2626";
    ctx.font = "900 54px Impact, sans-serif";
    ctx.fillText("VS", W / 2, 415);

    ctx.textAlign = "right";
    ctx.fillStyle = "#38bdf8";
    ctx.font = "900 28px Impact, sans-serif";
    ctx.fillText(f2.name, W - 95, 355);
    ctx.fillStyle = "#e5e5e5";
    ctx.font = "600 15px 'Trebuchet MS', sans-serif";
    ctx.fillText(`${f2.title} · Speciál: ${f2.specialName}`, W - 95, 382);
    ctx.fillStyle = "#fca5a5";
    ctx.fillText(`Fatality: ${f2.fatalityName}`, W - 95, 408);

    ctx.textAlign = "center";
    ctx.fillStyle = "#fde047";
    ctx.font = "700 16px 'Trebuchet MS', sans-serif";
    ctx.fillText("STISKNI ENTER PRO RYCHLÝ START SOUBOJE", W / 2, 480);
  }

  function render() {
    ctx.save();
    if (shake > 0) {
      ctx.translate((Math.random() - 0.5) * shake, (Math.random() - 0.5) * shake);
    }

    if (screen === "SELECT") {
      drawSelectScreen();
      ctx.restore();
      return;
    }

    drawArena();
    drawFighter(p1);
    drawFighter(p2);
    drawProjectiles();

    for (const pt of particles) {
      ctx.fillStyle = pt.color;
      ctx.fillRect(pt.x, pt.y, pt.size, pt.size);
    }

    ctx.textAlign = "center";
    for (const ft of floatingTexts) {
      ctx.font = "900 20px Impact, sans-serif";
      ctx.fillStyle = "#000";
      ctx.fillText(ft.text, ft.x + 2, ft.y + 2);
      ctx.fillStyle = ft.color;
      ctx.fillText(ft.text, ft.x, ft.y);
    }

    drawHUD();
    ctx.restore();
  }

  // =========================================================
  // UDÁLOSTI KLÁVESNICE A TLAČÍTEK
  // =========================================================
  window.addEventListener("keydown", (e) => {
    if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Space"].includes(e.code)) {
      e.preventDefault();
    }
    if (!keys.has(e.code)) {
      justPressed.add(e.code);
    }
    keys.add(e.code);

    if (e.code === "KeyP" && screen !== "SELECT") {
      paused = !paused;
    } else if (e.code === "Escape") {
      paused = false;
      screen = "SELECT";
      p1Locked = false;
      p2Locked = false;
      audio.stopMusic();
    } else if (e.code === "KeyM") {
      toggleSound();
    }
  });

  window.addEventListener("keyup", (e) => {
    keys.delete(e.code);
  });

  const btnMode = document.getElementById("btn-mode");
  const btnArena = document.getElementById("btn-arena");
  const btnSound = document.getElementById("btn-sound");
  const btnCrt = document.getElementById("btn-crt");
  const crtOverlay = document.getElementById("crt-overlay");

  function toggleSound() {
    const next = !audio.enabled;
    audio.setEnabled(next);
    btnSound.textContent = `ZVUK: ${next ? "ZAP" : "VYP"}`;
    if (next && screen !== "SELECT") audio.startMusic();
  }

  btnMode.addEventListener("click", () => {
    mode = mode === "2P" ? "CPU" : "2P";
    btnMode.textContent = mode === "2P" ? "REŽIM: 2 HRÁČI" : "REŽIM: 1P VS CPU";
    if (screen === "SELECT") {
      p1Locked = false;
      p2Locked = false;
    }
  });

  btnArena.addEventListener("click", () => {
    arenaIdx = (arenaIdx + 1) % ARENAS.length;
    btnArena.textContent = `ARÉNA: ${ARENAS[arenaIdx].name}`;
  });

  btnSound.addEventListener("click", toggleSound);

  btnCrt.addEventListener("click", () => {
    const off = crtOverlay.classList.toggle("off");
    btnCrt.textContent = `CRT: ${off ? "VYP" : "ZAP"}`;
  });

  function loop() {
    update();
    render();
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);
})();
