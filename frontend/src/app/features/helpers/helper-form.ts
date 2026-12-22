import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { HelperService } from '../../core/services/helper';
import { HelperEventService } from '../../core/services/helper-event';
import { AuthService } from '../../core/services/auth';
import { PilotService } from '../../core/services/pilot';
import {
    HelperEvent, HelperRegistrationRequest, daysOf, fullDate, shortDate, weekdayKey,
} from '../../core/models/helper.model';
import { LanguageSwitcherComponent } from '../../core/layout/language-switcher/language-switcher';

interface EventChoice {
    event: HelperEvent;
    days: string[];
    selected: Set<string>;
}

/**
 * The single public sign-up-or-edit helper form (tickets #54, #66). The
 * visitor sees every event open for sign-up and ticks the days per event.
 * Nothing is saved directly: the backend emails a confirmation link first.
 *
 * Only events with at least one ticked day are sent, so a later submission
 * for a second event keeps the days already confirmed for the first one.
 */
@Component({
    selector: 'app-helper-form',
    standalone: true,
    imports: [CommonModule, FormsModule, RouterLink, TranslatePipe, LanguageSwitcherComponent],
    templateUrl: './helper-form.html',
    styleUrls: ['./helpers.scss'],
})
export class HelperFormComponent implements OnInit {
    public firstName = '';
    public lastName = '';
    public phone = '';
    public email = '';
    public skills = '';

    public readonly choices = signal<EventChoice[]>([]);
    public readonly eventsLoading = signal(true);

    public isLoading = signal(false);
    public hasError = signal(false);
    public isSubmitted = signal(false);
    public errorMsg = 'HELPERS.FORM_FAILED';

    public readonly isLoggedIn = signal(false);

    public readonly weekdayKey = weekdayKey;
    public readonly shortDate = shortDate;
    public readonly fullDate = fullDate;

    private readonly helperService = inject(HelperService);
    private readonly helperEventService = inject(HelperEventService);
    private readonly authService = inject(AuthService);
    private readonly pilotService = inject(PilotService);

    public ngOnInit(): void {
        this.helperEventService.getOpen().subscribe({
            next: events => {
                this.choices.set(events.map(event => ({
                    event, days: daysOf(event.firstDay, event.lastDay), selected: new Set<string>(),
                })));
                this.eventsLoading.set(false);
            },
            error: () => {
                this.eventsLoading.set(false);
                this.hasError.set(true);
                this.errorMsg = 'HELPERS.EVENTS_FAILED';
            }
        });

        this.isLoggedIn.set(this.authService.isLoggedIn());
        if (!this.isLoggedIn()) {
            return;
        }
        // Best-effort prefill from the pilot profile.
        this.pilotService.getMyProfile().subscribe({
            next: profile => {
                this.firstName = profile.firstName ?? '';
                this.lastName = profile.lastName ?? '';
                this.phone = profile.phone ?? '';
                this.email = profile.email ?? '';
            },
            error: () => { /* fall back to a blank form */ }
        });
    }

    public isSelected(choice: EventChoice, day: string): boolean {
        return choice.selected.has(day);
    }

    public allSelected(choice: EventChoice): boolean {
        return choice.days.every(d => choice.selected.has(d));
    }

    public toggleDay(choice: EventChoice, day: string): void {
        if (choice.selected.has(day)) {
            choice.selected.delete(day);
        } else {
            choice.selected.add(day);
        }
        this.choices.update(list => [...list]);
    }

    public toggleAll(choice: EventChoice): void {
        if (this.allSelected(choice)) {
            choice.selected.clear();
        } else {
            choice.days.forEach(d => choice.selected.add(d));
        }
        this.choices.update(list => [...list]);
    }

    public submit(): void {
        const events = this.choices()
            .filter(c => c.selected.size > 0)
            .map(c => ({ eventId: c.event.id, dates: c.days.filter(d => c.selected.has(d)) }));
        if (events.length === 0) {
            this.hasError.set(true);
            this.errorMsg = 'HELPERS.DAYS_REQUIRED';
            return;
        }

        const request: HelperRegistrationRequest = {
            firstName: this.firstName,
            lastName: this.lastName,
            phone: this.phone,
            email: this.email,
            skills: this.skills,
            events,
        };

        this.isLoading.set(true);
        this.hasError.set(false);

        this.helperService.register(request).subscribe({
            next: () => {
                this.isLoading.set(false);
                this.isSubmitted.set(true);
            },
            error: (error: HttpErrorResponse) => {
                this.isLoading.set(false);
                this.hasError.set(true);
                this.errorMsg = error.status === 429 ? 'COMMON.RATE_LIMITED'
                    : error.status === 400 ? 'HELPERS.FORM_INVALID' : 'HELPERS.FORM_FAILED';
            }
        });
    }
}
