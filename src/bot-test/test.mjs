// Usage: node test.mjs <console pipe> <server log>
// Real clients on a real server: hitting, walls, pearls, loot and logging out.
import fs from 'node:fs'
import mineflayer from 'mineflayer'

const [pipe, log] = process.argv.slice(2)
const server = { host: '127.0.0.1', port: 25565, version: '1.21.11', auth: 'offline' }
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const command = async text => { fs.appendFileSync(pipe, text + '\n'); await sleep(400) }
const logged = text => fs.readFileSync(log, 'utf8').includes(text)
const failures = []

function check (name, ok, detail = '') {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail === '' ? '' : ` (${detail})`}`)
  if (!ok) failures.push(`${name} ${detail}`)
}

async function until (condition, ms) {
  for (const end = Date.now() + ms; Date.now() < end; await sleep(50)) if (condition()) return true
  return Boolean(condition())
}

async function join (username) {
  const bot = mineflayer.createBot({ ...server, username })
  bot.on('error', error => console.log(username, 'error', error.message))
  bot.on('kicked', reason => console.log(username, 'kicked', JSON.stringify(reason).slice(0, 300)))
  // Since 1.21.9 velocity arrives in blocks per tick, but mineflayer still divides it by 8000.
  bot._client.prependListener('entity_velocity', packet => {
    const { x, y, z } = packet.velocity
    packet.velocity = { x: x * 8000, y: y * 8000, z: z * 8000 }
  })
  bot.texts = []
  bot.on('message', message => bot.texts.push(message.toString()))
  let spawned = false
  bot.once('spawn', () => { spawned = true })
  if (!await until(() => spawned, 30000)) throw new Error(`${username} could not join`)
  await sleep(1500)
  return bot
}

const said = (bot, text, ms = 3000) => until(() => bot.texts.some(line => line.includes(text)), ms)
const place = async (name, x, z, yaw = 0) => { await command(`tp ${name} ${x} -60 ${z} ${yaw} 0`); await sleep(600) }
async function hit (attacker, victim) {
  const target = attacker.players[victim.username]?.entity
  if (!target) throw new Error(`${attacker.username} does not see ${victim.username}`)
  await attacker.lookAt(target.position.offset(0, 1.5, 0), true)
  attacker.attack(target)
  await sleep(400)
}
const wool = bot => bot.findBlocks({ matching: block => block.name === 'red_wool', maxDistance: 12, count: 500 })
async function walk (bot, yaw, ms) {
  await bot.look(yaw, 0, true)
  bot.setControlState('forward', true)
  await sleep(ms)
  bot.setControlState('forward', false)
  await sleep(300)
}
const EAST = -Math.PI / 2

async function test () {
  for (const rule of ['spawn_mobs', 'natural_health_regeneration']) await command(`gamerule ${rule} false`)
  await command('kill @e[type=!player]')
  const alice = await join('Alice')
  let bob = await join('Bob')
  await command('op Alice')
  bob.setSettings({ locale: 'hu_hu' })

  // ---- Wand and area: 0..20 ----
  alice.chat('/combat wand')
  check('gives the wand', await until(() => alice.inventory.items().some(item => item.name === 'blaze_rod'), 3000), alice.texts.slice(-3).join(' / '))
  alice.setQuickBarSlot(alice.inventory.items().find(item => item.name === 'blaze_rod').slot - 36)
  await place('Alice', 0.5, 0.5)
  alice._client.write('block_dig', { status: 0, location: { x: 0, y: -61, z: 0 }, face: 1, sequence: 1 })
  check('left click selects', await said(alice, 'First corner: 0, -61, 0'), alice.texts.slice(-2).join(' / '))
  await place('Alice', 19.5, 19.5)
  await alice.activateBlock(alice.blockAt(alice.entity.position.offset(0, -1, 0)))
  check('right click selects', await said(alice, 'Selected: 20x1x20'), alice.texts.slice(-2).join(' / '))
  alice.chat('/combat area create arena')
  check('creates the area', await said(alice, 'PvP area arena is ready'), alice.texts.slice(-2).join(' / '))

  // ---- Combat and the wall ----
  await place('Alice', 17.5, 10.5)
  await place('Bob', 15.5, 10.5)
  check('no wall without combat', wool(alice).length === 0, `${wool(alice).length} blocks`)
  await hit(alice, bob)
  check('attacker is told', await said(alice, 'You are in combat'))
  check('victim is told in Hungarian', await said(bob, 'Harcban vagy'), bob.texts.slice(-2).join(' / '))
  check('red wool wall appears', await until(() => wool(alice).length > 20, 2000), `${wool(alice).length} blocks`)
  check('wall is just outside', wool(alice).every(block => block.x === 20), JSON.stringify(wool(alice)[0] ?? null))
  await command('execute if block 20 -60 10 air')
  check('the world has no wool', await until(() => logged('Test passed'), 2000))

  await walk(alice, EAST, 1500)
  check('cannot walk out', alice.entity.position.x < 20.3, `x ${alice.entity.position.x.toFixed(2)}`)
  alice.chat('/spawn')
  check('command is blocked', await said(alice, "can't use this command"))

  await command('give Alice minecraft:ender_pearl 4')
  await sleep(300)
  await alice.equip(alice.inventory.items().find(item => item.name === 'ender_pearl'), 'hand')
  await hit(alice, bob)
  await alice.look(EAST, 0.5, true)
  alice.activateItem()
  await sleep(2500)
  check('pearl does not get out', alice.entity.position.x < 20.3, `x ${alice.entity.position.x.toFixed(2)}`)

  check('combat ends', await said(alice, 'no longer in combat', 17000))
  check('wall goes away', await until(() => wool(alice).length === 0, 2000), `${wool(alice).length} blocks`)
  await place('Alice', 18.5, 10.5)
  await walk(alice, EAST, 1500)
  check('can walk out after combat', alice.entity.position.x > 20.5, `x ${alice.entity.position.x.toFixed(2)}`)

  // ---- Jumping out ----
  const escape = async (name, x, y, z, limit, blows = 0) => {
    await sleep(500)
    await command(`tp Alice ${x} ${y} ${z} -90 0`)
    let furthest = -99
    let highest = -99
    const watch = () => { furthest = Math.max(furthest, alice.entity.position.x); highest = Math.max(highest, alice.entity.position.y) }
    alice.on('move', watch)
    await alice.look(EAST, 0, true)
    if (blows === 0) {
      for (const state of ['forward', 'sprint', 'jump']) alice.setControlState(state, true)
      await sleep(4000)
      alice.clearControlStates()
    }
    for (let i = 0; i < blows; i++) { await hit(bob, alice).catch(() => {}); await sleep(500) }
    await sleep(700)
    alice.off('move', watch)
    check(name, alice.entity.position.x < limit && furthest < limit + 0.8, `ends at ${alice.entity.position.toString()}, furthest x ${furthest.toFixed(2)}, highest y ${highest.toFixed(2)}`)
  }
  const fight = async (x = 15.5) => { await command('effect give @a minecraft:instant_health 1 5'); 
    for (const name of ['Alice', 'Bob']) await command(`combat untag ${name}`)
    await place('Alice', x, 10.5)
    await place('Bob', x - 2, 10.5)
    alice.texts.length = 0
    await hit(bob, alice)
    check(`hit at ${x} starts combat`, await said(alice, 'You are in combat'), `Alice ${alice.entity.position}, Bob ${bob.entity.position}`)
  }
  await fight()
  await escape('cannot sprint-jump out', 16.5, -60, 10.5, 20.99)
  await fight()
  await command('fill 18 -60 9 19 -57 11 stone')
  await escape('cannot jump out from a high spot', 18.5, -56, 10.5, 20.99)
  await fight()
  await command('fill 20 -60 0 20 -59 19 stone')
  await escape('cannot jump over a low wall outside', 18.5, -56, 10.5, 20.99)
  await command('fill 18 -60 0 20 -57 19 air')
  await fight()
  await command('give Bob minecraft:stick[enchantments={knockback:5}]')
  await sleep(300)
  await bob.equip(bob.inventory.items().find(item => item.name === 'stick'), 'hand')
  await command('tp Bob 16.5 -60 10.5')
  await escape('cannot be knocked out', 18.5, -60, 10.5, 20.99, 3)
  await command('clear Bob')
  for (const name of ['Alice', 'Bob']) await command(`combat untag ${name}`)

  // An area with only the floor selected, and a first hit in mid-air
  await place('Alice', 40.5, 0.5)
  alice.chat('/combat wand')
  await sleep(300)
  await alice.equip(alice.inventory.items().find(item => item.name === 'blaze_rod'), 'hand')
  alice._client.write('block_dig', { status: 0, location: { x: 40, y: -61, z: 0 }, face: 1, sequence: 2 })
  await place('Alice', 59.5, 19.5)
  await alice.activateBlock(alice.blockAt(alice.entity.position.offset(0, -1, 0)))
  await sleep(300)
  alice.chat('/combat area create pit pvp exact')
  check('exact area is made from the floor', await said(alice, 'PvP area pit is ready (20x1x20)'), alice.texts.slice(-2).join(' / '))
  await fight(55.5)
  await escape('exact area: cannot sprint-jump out', 56.5, -60, 10.5, 60.99)
  await fight(55.5)
  await command('fill 57 -60 9 58 -57 11 stone')
  await escape('exact area: cannot jump out from a high spot', 57.5, -56, 10.5, 60.99)
  await command('fill 57 -60 9 58 -57 11 air')
  await sleep(200)
  await command('combat untag Alice')
  await command('combat untag Bob')
  await place('Alice', 58.5, 10.5)
  await walk(alice, EAST, 1500)
  check('exact area: can walk out after combat', alice.entity.position.x > 60.5, `x ${alice.entity.position.x.toFixed(2)}`)

  // ---- Kill: summary and loot ----
  await place('Alice', 10.5, 10.5)
  await place('Bob', 12.5, 10.5)
  await command('give Bob minecraft:diamond 5')
  await command('give Alice minecraft:netherite_sword[enchantments={sharpness:100}]')
  const carl = await join('Carl')
  await place('Carl', 12.5, 14.5)
  await alice.equip(alice.inventory.items().find(item => item.name === 'netherite_sword'), 'hand')
  await sleep(1500)
  await command('effect clear Bob')
  await hit(alice, bob)
  check('fight summary', await said(alice, 'You beat Bob'), alice.texts.slice(-3).join(' / '))
  check('combat ends with the kill', await until(() => alice.texts.slice(-3).some(line => line.includes('no longer in combat')), 2000), alice.texts.at(-1))
  // Drops fly in random directions: bring them to one spot
  const gather = async () => { await sleep(1000); await command('tp @e[type=item] 5.5 -60 5.5'); await sleep(1200) }
  await place('Carl', 5.5, 5.5)
  await gather()
  const diamonds = bot => bot.inventory.items().filter(item => item.name === 'diamond').reduce((sum, item) => sum + item.count, 0)
  check('loot is protected from others', diamonds(carl) === 0, `${diamonds(carl)} diamonds`)
  await place('Carl', 2.5, 15.5)
  await place('Alice', 5.5, 5.5)
  check('killer can take it', await until(() => diamonds(alice) === 5, 3000), `${diamonds(alice)} diamonds`)

  // ---- Logging out ----
  await sleep(1500)
  await place('Alice', 12.5, 10.5)
  await place('Bob', 14.5, 10.5)
  await command('give Bob minecraft:emerald 3')
  await command('clear Alice minecraft:netherite_sword')
  await sleep(500)
  await hit(alice, bob)
  check('in combat again', await until(() => alice.texts.at(-1)?.includes('You are in combat'), 2000), alice.texts.at(-1))
  bob.quit()
  check('logging out is announced', await said(alice, 'Bob logged out while fighting Alice', 4000), alice.texts.slice(-3).join(' / '))
  check('log says killed', await until(() => logged('DISCONNECTED, killed'), 2000))
  await place('Alice', 5.5, 5.5)
  await gather()
  check('items were dropped', await until(() => alice.inventory.items().some(item => item.name === 'emerald'), 3000))
  // Free for everyone after 10 seconds
  await place('Alice', 12.5, 10.5)
  await command('summon item 5.5 -60 5.5 {Item:{id:"minecraft:gold_ingot",count:1}}')
  await place('Carl', 5.5, 5.5)
  check('other items are not protected', await until(() => carl.inventory.items().some(item => item.name === 'gold_ingot'), 3000))
  bob = await join('Bob')
  check('told on the next join', await said(bob, 'logged out in combat'), bob.texts.slice(-2).join(' / '))
  check('comes back without the items', !bob.inventory.items().some(item => item.name === 'emerald'))
  for (const bot of [alice, bob, carl]) bot.quit()
}

try {
  await test()
} catch (error) {
  check('the test ran to the end', false, error.stack)
}
fs.writeFileSync('bot-failures.txt', failures.join('\n'))
console.log(failures.length === 0 ? 'ALL PASS' : `${failures.length} FAILED`)
process.exit(failures.length === 0 ? 0 : 1)
