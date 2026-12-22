/** Matches the backend's HelperEventStatus enum (ticket #66). */
export type HelperEventStatus = 'DRAFT' | 'OPEN' | 'CLOSED' | 'ARCHIVED';

export const ALL_EVENT_STATUSES: HelperEventStatus[] = ['DRAFT', 'OPEN', 'CLOSED', 'ARCHIVED'];

/** An event helpers can sign up for, e.g. "Flatlands HG 2027". Dates are ISO strings (yyyy-MM-dd). */
export interface HelperEvent {
    id: number;
    name: string;
    firstDay: string;
    lastDay: string;
    registrationDeadline: string | null;
    status: HelperEventStatus;
    description: string | null;
    /** True if sign-ups and changes are accepted today. */
    registrationOpen: boolean;
}

/** Body for creating/changing an event (ORGANIZER). */
export interface HelperEventRequest {
    name: string;
    firstDay: string;
    lastDay: string;
    registrationDeadline: string | null;
    status: HelperEventStatus;
    description: string | null;
}

/** Days at one event. In a registration, an empty list withdraws the helper from that event. */
export interface HelperEventDays {
    eventId: number;
    eventName?: string;
    dates: string[];
}

/**
 * Body for POST /helpers/register - the single public create-or-update form.
 * Only the events listed are changed; days at other events stay as they are.
 */
export interface HelperRegistrationRequest {
    firstName: string;
    lastName: string;
    phone: string;
    email: string;
    skills: string;
    events: HelperEventDays[];
}

/** Reduced view from GET /helpers/public - no login required. */
export interface HelperPublicDto {
    firstName: string;
    skills: string;
    events: HelperEventDays[];
}

/** Full record from GET /helpers - ORGANIZER and ADMIN only. */
export interface HelperAdminDto {
    id: number;
    firstName: string;
    lastName: string;
    phone: string;
    email: string;
    skills: string;
    events: HelperEventDays[];
}

/** Per-day overview of one event. */
export interface HelperDayCoverage {
    date: string;
    helperCount: number;
    helpers: string[];
}

const WEEKDAYS = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];

/** All ISO dates from first to last day, inclusive. */
export function daysOf(firstDay: string, lastDay: string): string[] {
    const days: string[] = [];
    const current = new Date(`${firstDay}T00:00:00Z`);
    const last = new Date(`${lastDay}T00:00:00Z`);
    while (current <= last && days.length < 366) {
        days.push(current.toISOString().slice(0, 10));
        current.setUTCDate(current.getUTCDate() + 1);
    }
    return days;
}

/** Translation key of the short weekday, e.g. 'HELPERS.DAY_SHORT_MONDAY'. */
export function weekdayKey(isoDate: string): string {
    return `HELPERS.DAY_SHORT_${WEEKDAYS[new Date(`${isoDate}T00:00:00Z`).getUTCDay()]}`;
}

/** "26.07." */
export function shortDate(isoDate: string): string {
    const [, month, day] = isoDate.split('-');
    return `${day}.${month}.`;
}

/** "26.07.2027" */
export function fullDate(isoDate: string | null): string {
    if (!isoDate) {
        return '';
    }
    const [year, month, day] = isoDate.split('-');
    return `${day}.${month}.${year}`;
}
