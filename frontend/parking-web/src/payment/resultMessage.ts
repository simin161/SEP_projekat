import type { Order } from '../parking/types'

export interface ResultMessage {
  tone: 'success' | 'pending' | 'failure'
  title: string
  text: string
}

/** What the driver is told after the PSP sends them back, based only on the order status from the server. */
export function resultMessage(order: Order | undefined, timedOut: boolean): ResultMessage {
  if (order === undefined) {
    return timedOut
      ? { tone: 'failure', title: 'Plaćanje nije pronađeno', text: 'Proverite aktivne sesije ili napravite novu narudžbinu.' }
      : processing()
  }
  switch (order.status) {
    case 'COMPLETED':
      return { tone: 'success', title: 'Parking je aktiviran', text: 'Tačan kraj parkiranja vidite u aktivnim sesijama.' }
    case 'EXPIRED':
    case 'FAILED':
      return { tone: 'failure', title: 'Plaćanje nije uspelo', text: 'Parking nije aktiviran.' }
    case 'REFUND_REQUIRED':
    case 'REFUNDED':
      return {
        tone: 'failure',
        title: 'Parking nije aktiviran',
        text: 'Plaćanje je primljeno, ali parking nije aktiviran. Iznos će biti vraćen.',
      }
    case 'PENDING_PAYMENT':
    case 'PAID':
      return timedOut
        ? { tone: 'pending', title: 'Potvrda plaćanja kasni', text: 'Proverite aktivne sesije za nekoliko minuta.' }
        : processing()
  }
}

function processing(): ResultMessage {
  return { tone: 'pending', title: 'Plaćanje se obrađuje…', text: 'Stranica će se sama osvežiti kada stigne potvrda.' }
}
