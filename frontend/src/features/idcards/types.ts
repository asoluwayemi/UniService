import { useEffect, useState } from 'react';
import { httpClient } from '../../app/httpClient';

export type CardStatus = 'ACTIVE' | 'LOST' | 'CANCELLED' | 'REPLACED';
export type DisplayStatus = CardStatus | 'EXPIRED';
export type RequestReason = 'FIRST_CARD' | 'LOST' | 'DAMAGED' | 'CHANGE_OF_DETAILS' | 'EXPIRED';
export type RequestStatus = 'REQUESTED' | 'ISSUED' | 'DECLINED' | 'CANCELLED';

export interface IdCard {
  id: number;
  cardNumber: string;
  verificationCode: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  unitName: string | null;
  category: 'ACADEMIC' | 'NON_ACADEMIC' | null;
  issuedOn: string;
  expiresOn: string;
  status: CardStatus;
  displayStatus: DisplayStatus;
  issuedBy: string;
  endedAt: string | null;
  endReason: string | null;
}

export interface CardRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  reason: RequestReason;
  note: string | null;
  hasPhoto: boolean;
  status: RequestStatus;
  decisionComment: string | null;
  createdAt: string;
  decidedAt: string | null;
  issuedCardId: number | null;
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  unitName: string | null;
  hasPhoto: boolean;
  activeCardNumber: string | null;
  suggestedExpiry: string;
}

export interface MyCards { cards: IdCard[]; requests: CardRequest[]; hasPhoto: boolean }

export interface CardVerification {
  status: 'VALID' | 'EXPIRED' | 'LOST' | 'CANCELLED' | 'REPLACED' | 'NOT_FOUND';
  valid: boolean;
  cardNumber: string | null;
  staffName: string | null;
  staffNumber: string | null;
  designation: string | null;
  unitName: string | null;
  expiresOn: string | null;
  institution: string;
  hasPhoto: boolean;
}

export const REASON: Record<RequestReason, string> = {
  FIRST_CARD: 'First card',
  LOST: 'Card lost',
  DAMAGED: 'Card damaged',
  CHANGE_OF_DETAILS: 'Details have changed',
  EXPIRED: 'Card expired',
};

export const CARD_STATUS: Record<DisplayStatus, { label: string; color: 'success' | 'default' | 'error' | 'warning' }> = {
  ACTIVE: { label: 'Valid', color: 'success' },
  EXPIRED: { label: 'Expired', color: 'warning' },
  LOST: { label: 'Lost', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
  REPLACED: { label: 'Replaced', color: 'default' },
};

export const REQUEST_STATUS: Record<RequestStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' }> = {
  REQUESTED: { label: 'With HR', color: 'warning' },
  ISSUED: { label: 'Card issued', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Withdrawn', color: 'default' },
};

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/**
 * Loads an image through the authenticated API (an <img src> would not send the bearer token) and gives back an
 * object URL, or null while loading or when there is none. Change {@code version} to load it again.
 */
export function useApiImage(path: string | null, version = 0): string | null {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    if (!path) {
      setUrl(null);
      return;
    }
    let objectUrl: string | null = null;
    let cancelled = false;
    httpClient
      .get<Blob>(path, { responseType: 'blob' })
      .then((res) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(res.data);
        setUrl(objectUrl);
      })
      .catch(() => !cancelled && setUrl(null));
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [path, version]);
  return url;
}

export async function downloadCard(card: Pick<IdCard, 'id' | 'cardNumber'>): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/id-cards/${card.id}/pdf`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `ID-card-${card.cardNumber.replace(/[^A-Za-z0-9]+/g, '-')}.pdf`;
  a.click();
  URL.revokeObjectURL(url);
}

export const PHOTO_HINT = 'A clear, recent head-and-shoulders photo on a plain background, JPEG or PNG.';
