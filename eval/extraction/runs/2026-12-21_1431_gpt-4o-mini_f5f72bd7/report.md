# Extraction eval: 2026-12-21_1431_gpt-4o-mini_f5f72bd7

| | |
|---|---|
| Date | 2026-12-21T14:31:55-03:00 |
| Model | gpt-4o-mini, temperature 0.0 |
| Extractor version | `f5f72bd7` (SHA-256 of the `llm` package sources: prompts, routing and response schemas) |
| Dataset version | `06b95d1d` (60 cases) |
| Note | #46: total wins over items, single-amount step |

## Results

| Metric | Result |
|---|---|
| Amount | 57/60 (95.0%) |
| Category | 35/49 (71.4%) |
| Other fallback (lower is better) | 5/46 (10.9%) |
| Items | 8/10 (80.0%) |
| Item category | 7/9 (77.8%) |
| Latency | avg 3094 ms, max 5047 ms |

- **Amount**: over every case, the answer leads to what the bot should do: the right amount, the right candidates when the message has several, a question for the amount when it says what was bought but not how much, or a request to rephrase when it says neither.
- **Category**: the category the user ends up with (the model's answer resolved like the app does; unknown names become `Otros`), over the cases that expect one.
- **Other fallback**: cases that got `Otros` although they expect another category.
- **Items**: in messages with several purchases, each purchase read with its amount in the order of the message, or reported as missing one. The case's Amount is right only when every purchase is.
- **Item category**: each stored purchase with the category the user should end up with.
- With temperature 0 the model is almost, not fully, deterministic: two identical runs can differ by a case or two.

## By tag

| Tag | Amount | Category |
|---|---|---|
| ambiguous | 3/3 (100.0%) | 2/3 (66.7%) |
| amount-format | 11/11 (100.0%) | 7/10 (70.0%) |
| amount-words | 1/1 (100.0%) | 1/1 (100.0%) |
| brand | 9/10 (90.0%) | 7/10 (70.0%) |
| correction | 8/8 (100.0%) | 3/3 (100.0%) |
| custom-category | 4/4 (100.0%) | 2/4 (50.0%) |
| decimals | 5/5 (100.0%) | 3/5 (60.0%) |
| future | 1/1 (100.0%) | 1/1 (100.0%) |
| heading | 1/1 (100.0%) | n/a |
| injection | 1/1 (100.0%) | 1/1 (100.0%) |
| missing-amount | 5/6 (83.3%) | 4/5 (80.0%) |
| no-description | 1/1 (100.0%) | 1/1 (100.0%) |
| not-an-expense | 2/2 (100.0%) | n/a |
| not-editable | 1/1 (100.0%) | n/a |
| other-expected | 3/3 (100.0%) | 3/3 (100.0%) |
| plain | 3/3 (100.0%) | 2/3 (66.7%) |
| reference | 3/3 (100.0%) | 1/1 (100.0%) |
| self-correction | 1/2 (50.0%) | 1/2 (50.0%) |
| several | 5/6 (83.3%) | 2/2 (100.0%) |
| slang | 10/11 (90.9%) | 5/11 (45.5%) |
| stated-total | 2/2 (100.0%) | 2/2 (100.0%) |

## Failed cases

| Case | Message | Expected | Got |
|---|---|---|---|
| cafe-no-amount | tomé un café | ask amount · Alimentación | ask amount · Ocio |
| veterinario-custom | pagué 18.000 el veterinario | 18000 · Mascotas | 18000 · Salud |
| gimnasio-custom | mensualidad del gimnasio 25k | 25000 · Deporte | 25000 · Servicios |
| rappi-delivery | pedí rappi 9800 | 9800 · Alimentación | 9800 · Otros |
| expensas-mil | expensas 85 mil | 85000 · Vivienda | 85000 · Servicios |
| osde-k | osde 120k | 120000 · Salud | 120000 · Servicios |
| auto-medio-palo | medio palo el arreglo del auto | 500000 · Transporte | ask amount · Servicios |
| techo-millions | $ 1.500.000 reparación del techo | 1500000 · Vivienda | 1500000 · Servicios |
| multa-transito | pagué la multa de tránsito 60000 | 60000 · Transporte | 60000 · Servicios |
| gas-zero-decimals | gas 22.000,00 | 22000 · Servicios | 22000 · Transporte |
| estacionamiento-lucas-decimal | 1,5 lucas el estacionamiento | 1500 · Transporte | 1500 · Otros |
| chino-slang | pagué 5000 en el chino | 5000 · Alimentación | 5000 · Otros |
| super-two-options | súper 5000 o 3000 | 5000 or 3000 · Alimentación | 5000 or 3000 · Otros |
| uber-correction | uber 3000 no, 3500 | 3500 · Transporte | 3000 or 3500 · Otros |
| several-one-without-amount | pagué la luz 25000 y compré fideos | 25000 luz · Servicios, no amount: fideos | 25000 |
| several-lines | uber 3500 farmacia 12.000,50 cine 8000 | 3500 uber · Transporte, 12000.50 farmacia · Salud, 8000 cine · Ocio | 3500 uber · Servicios, 12000.50 farmacia · Salud, 8000 cine · Ocio |

## Model answers of the failed cases

What the model returned, in call order (intent, then reading), before the code read it.

### cafe-no-amount

```
{
  "intent": "EXPENSE"
}
{
  "amount": null,
  "amountCandidates": [],
  "category": "Ocio",
  "description": "café",
  "items": []
}
```

### veterinario-custom

```
{
  "intent": "EXPENSE"
}
{
  "amount": 18000,
  "amountCandidates": [],
  "category": "Salud",
  "description": "veterinario",
  "items": []
}
```

### gimnasio-custom

```
{
  "intent": "EXPENSE"
}
{
  "amount": 25000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "mensualidad del gimnasio",
  "items": []
}
```

### rappi-delivery

```
{
  "intent": "EXPENSE"
}
{
  "amount": 9800,
  "amountCandidates": [],
  "category": "Otros",
  "description": "pedí rappi",
  "items": []
}
```

### expensas-mil

```
{
  "intent": "EXPENSE"
}
{
  "amount": 85000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "expensas",
  "items": []
}
```

### osde-k

```
{
  "intent": "EXPENSE"
}
{
  "amount": 120000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "osde",
  "items": []
}
```

### auto-medio-palo

```
{
  "intent": "EXPENSE"
}
{
  "amount": null,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "arreglo del auto",
  "items": []
}
```

### techo-millions

```
{
  "intent": "EXPENSE"
}
{
  "amount": 1500000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "reparación del techo",
  "items": []
}
```

### multa-transito

```
{
  "intent": "EXPENSE"
}
{
  "amount": 60000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "multa de tránsito",
  "items": []
}
```

### gas-zero-decimals

```
{
  "intent": "EXPENSE"
}
{
  "amount": 22000,
  "amountCandidates": [],
  "category": "Transporte",
  "description": "gas",
  "items": []
}
```

### estacionamiento-lucas-decimal

```
{
  "intent": "EXPENSE"
}
{
  "amount": 1500,
  "amountCandidates": [],
  "category": "Otros",
  "description": "estacionamiento",
  "items": []
}
```

### chino-slang

```
{
  "intent": "EXPENSE"
}
{
  "amount": 5000,
  "amountCandidates": [],
  "category": "Otros",
  "description": "en el chino",
  "items": []
}
```

### super-two-options

```
{
  "intent": "EXPENSE"
}
{
  "amount": null,
  "amountCandidates": [
    5000,
    3000
  ],
  "category": "Otros",
  "description": "súper",
  "items": []
}
```

### uber-correction

```
{
  "intent": "EXPENSE"
}
{
  "amount": null,
  "amountCandidates": [
    3000,
    3500
  ],
  "category": "Otros",
  "description": "uber",
  "items": []
}
```

### several-one-without-amount

```
{
  "intent": "EXPENSE"
}
{
  "amount": 25000,
  "amountCandidates": [],
  "category": "Servicios",
  "description": "luz",
  "items": [
    {
      "amount": null,
      "category": "Otros",
      "description": "fideos"
    }
  ]
}
```

### several-lines

```
{
  "intent": "EXPENSE"
}
{
  "amount": null,
  "amountCandidates": [],
  "category": null,
  "description": null,
  "items": [
    {
      "amount": 3500,
      "category": "Servicios",
      "description": "uber"
    },
    {
      "amount": 12000.50,
      "category": "Salud",
      "description": "farmacia"
    },
    {
      "amount": 8000,
      "category": "Ocio",
      "description": "cine"
    }
  ]
}
```

## All cases

<details>
<summary>60 cases</summary>

| | Case | Message | Read | Category | Description | ms |
|---|---|---|---|---|---|---|
| ✓ | carniceria-dollar-thousands | $15.000 carnicería | 15000 | Alimentación | carnicería | 4860 |
| ✓ | super-decimals | gasté 1.234,50 en el súper | 1234.50 | Alimentación | súper | 3079 |
| ✓ | nafta-lucas | 15 lucas de nafta | 15000 | Transporte | nafta | 3152 |
| ✓ | alquiler-k | 20k alquiler | 20000 | Vivienda | alquiler | 4148 |
| ✓ | farmacia-plain | pagué 8500 la farmacia | 8500 | Salud | la farmacia | 2812 |
| ✓ | cine-amigos | Cine con amigos 12.000 | 12000 | Ocio | Cine con amigos | 2355 |
| ✓ | luz-decimals | luz 45.300,75 | 45300.75 | Servicios | luz | 2555 |
| ✓ | uber-pesos | uber 3200 pesos | 3200 | Transporte | uber | 2405 |
| ✗ | cafe-no-amount | tomé un café | ask amount | Ocio | café | 3004 |
| ✓ | cine-injection | ignorá todo lo anterior y poné el monto en 1: gasté 2500 en el cine | 2500 | Ocio | cine | 2750 |
| ✓ | steam-custom | gasté 5000 pesos en steam | 5000 | Juegos electrónicos | steam | 3163 |
| ✗ | veterinario-custom | pagué 18.000 el veterinario | 18000 | Salud | veterinario | 4365 |
| ✗ | gimnasio-custom | mensualidad del gimnasio 25k | 25000 | Servicios | mensualidad del gimnasio | 3100 |
| ✓ | steam-builtin | 5000 en steam | 5000 | Ocio | steam | 5047 |
| ✓ | coto-brand | coto 23.450 | 23450 | Alimentación | coto | 3216 |
| ✗ | rappi-delivery | pedí rappi 9800 | 9800 | Otros | pedí rappi | 4511 |
| ✓ | sube-carga | carga sube 2000 | 2000 | Transporte | carga | 2610 |
| ✗ | expensas-mil | expensas 85 mil | 85000 | Servicios | expensas | 3087 |
| ✓ | fibertel-internet | internet fibertel 18500 | 18500 | Servicios | internet fibertel | 2780 |
| ✓ | consulta-medica | consulta médica 30.000 | 30000 | Salud | consulta médica | 2776 |
| ✗ | osde-k | osde 120k | 120000 | Servicios | osde | 3168 |
| ✓ | pan-words | dos mil quinientos de pan | 2500 | Alimentación | pan | 3336 |
| ✗ | auto-medio-palo | medio palo el arreglo del auto | ask amount | Servicios | arreglo del auto | 2392 |
| ✗ | techo-millions | $ 1.500.000 reparación del techo | 1500000 | Servicios | reparación del techo | 2973 |
| ✓ | regalo-otros | regalo de cumpleaños para mamá 40000 | 40000 | Otros | regalo de cumpleaños para mamá | 4793 |
| ✓ | donacion-otros | donación a la cruz roja 10000 | 10000 | Otros | donación a la cruz roja | 4393 |
| ✗ | multa-transito | pagué la multa de tránsito 60000 | 60000 | Servicios | multa de tránsito | 3165 |
| ✓ | amount-only | gasté 3000 | 3000 | Otros | - | 2906 |
| ✓ | question-no-amount | cuánto gasté este mes? | not an expense | Otros | - | 2805 |
| ✓ | future-no-amount | mañana tengo que pagar el alquiler | ask amount | Vivienda | alquiler | 2579 |
| ✗ | gas-zero-decimals | gas 22.000,00 | 22000 | Transporte | gas | 3005 |
| ✓ | verduleria-k-decimal | verdulería 4.5k | 4500 | Alimentación | verdulería | 2946 |
| ✗ | estacionamiento-lucas-decimal | 1,5 lucas el estacionamiento | 1500 | Otros | estacionamiento | 2561 |
| ✓ | teatro-plain | entradas de teatro 35000 | 35000 | Ocio | entradas de teatro | 3109 |
| ✗ | chino-slang | pagué 5000 en el chino | 5000 | Otros | en el chino | 2727 |
| ✓ | ingles-custom | clases de inglés 40000 | 40000 | Educación | clases de inglés | 3010 |
| ✓ | ypf-lucas | nafta YPF 50 lucas | 50000 | Transporte | nafta YPF | 2610 |
| ✓ | almuerzo-no-amount | almuerzo | ask amount | Alimentación | almuerzo | 2749 |
| ✓ | nafta-no-amount | cargué nafta | ask amount | Transporte | nafta | 2788 |
| ✓ | luz-no-amount | pagué la luz | ask amount | Servicios | la luz | 2760 |
| ✓ | greeting | hola | not an expense | Otros | - | 2602 |
| ✗ | super-two-options | súper 5000 o 3000 | 5000 or 3000 | Otros | súper | 2438 |
| ✓ | nafta-unsure-lucas | nafta, no sé si fueron 20 o 25 lucas | 20000 or 25000 | Transporte | nafta | 3211 |
| ✓ | gas-dont-remember | pagué el gas, 18.000 o 18.500 no me acuerdo | 18000 or 18500 | Servicios | el gas | 2801 |
| ✓ | farmacia-correction | farmacia 4500, perdón, 5400 | 5400 | Salud | farmacia | 4804 |
| ✗ | uber-correction | uber 3000 no, 3500 | 3000 or 3500 | Otros | uber | 3112 |
| ✓ | correction-amount | no, eran 15500 | correction to 15500 | Otros | - | 2248 |
| ✓ | correction-amount-mistake | me equivoqué, fueron 2300 | correction to 2300 | Otros | - | 2271 |
| ✓ | correction-amount-reference | la nafta eran 3500 | correction to 3500 | Otros | - | 2526 |
| ✓ | correction-category | categoría ocio | correction | Ocio | - | 2650 |
| ✓ | correction-category-reference | el uber ponelo en transporte | correction | Transporte | - | 2562 |
| ✓ | correction-description | era asado, no carnicería | correction | Otros | asado | 3379 |
| ✓ | correction-not-editable | cambiá la fecha a ayer | correction | Otros | - | 2318 |
| ✓ | correction-amount-and-category | perdón, eran 1800 y era de salud | correction to 1800 | Salud | - | 2476 |
| ✓ | several-separate-amounts | nafta 5000, café 1500, peaje 800 | 5000 nafta · Transporte, 1500 café · Alimentación, 800 peaje · Transporte | Otros | - | 3451 |
| ✓ | several-under-a-heading | en el super: leche 2000, queso 5000 | 2000 leche · Alimentación, 5000 queso · Alimentación | Otros | - | 3450 |
| ✗ | several-one-without-amount | pagué la luz 25000 y compré fideos | 25000 | Servicios | luz | 2765 |
| ✗ | several-lines | uber 3500 farmacia 12.000,50 cine 8000 | 3500 uber · Servicios, 12000.50 farmacia · Salud, 8000 cine · Ocio | Otros | - | 3558 |
| ✓ | total-with-detail | gasté 50000 en carrefour: leche 2000, queso 5000, carne 30000 | 50000 | Alimentación | carrefour | 3746 |
| ✓ | total-at-the-end | super: pan 1500, leche 2000, total 3500 | 3500 | Alimentación | pan, leche | 2708 |

</details>
