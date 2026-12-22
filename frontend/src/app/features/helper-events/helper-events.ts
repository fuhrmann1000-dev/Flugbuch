import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { HelperEventService } from '../../core/services/helper-event';
import { AuthService } from '../../core/services/auth';
import {
    ALL_EVENT_STATUSES, HelperEvent, HelperEventRequest, fullDate,
} from '../../core/models/helper.model';

/**
 * Organizer page for helper events (ticket #66): create an event with first
 * and last day, optional registration deadline and status; change or delete
 * it. Events with sign-ups cannot be deleted, they are archived instead -
 * their personal data is then removed automatically after the retention period.
 */
@Component({
    selector: 'app-helper-events',
    standalone: true,
    imports: [CommonModule, FormsModule, RouterLink, TranslatePipe],
    templateUrl: './helper-events.html',
    styleUrls: ['../helpers-list/helpers-list.scss'],
})
export class HelperEventsComponent implements OnInit {
    public readonly statuses = ALL_EVENT_STATUSES;
    public readonly events = signal<HelperEvent[]>([]);
    public readonly isOrganizer = signal(false);
    public readonly errorMsg = signal<string | null>(null);
    public readonly isSaving = signal(false);

    public editingId: number | null = null;
    public form: HelperEventRequest = HelperEventsComponent.emptyForm();

    public readonly fullDate = fullDate;

    private readonly helperEventService = inject(HelperEventService);
    private readonly authService = inject(AuthService);
    private readonly translate = inject(TranslateService);

    private static emptyForm(): HelperEventRequest {
        return { name: '', firstDay: '', lastDay: '', registrationDeadline: null, status: 'DRAFT', description: null };
    }

    public ngOnInit(): void {
        this.isOrganizer.set(this.authService.isOrganizer());
        if (this.isOrganizer()) {
            this.load();
        }
    }

    public load(): void {
        this.helperEventService.getAll().subscribe({
            next: events => this.events.set(events),
            error: () => this.errorMsg.set('HELPERS.EVENTS_FAILED')
        });
    }

    public edit(event: HelperEvent): void {
        this.editingId = event.id;
        this.form = {
            name: event.name,
            firstDay: event.firstDay,
            lastDay: event.lastDay,
            registrationDeadline: event.registrationDeadline,
            status: event.status,
            description: event.description,
        };
        this.errorMsg.set(null);
    }

    public cancel(): void {
        this.editingId = null;
        this.form = HelperEventsComponent.emptyForm();
        this.errorMsg.set(null);
    }

    public save(): void {
        if (!this.form.name.trim() || !this.form.firstDay || !this.form.lastDay) {
            this.errorMsg.set('HELPERS.EVENT_REQUIRED_FIELDS');
            return;
        }
        if (this.form.lastDay < this.form.firstDay) {
            this.errorMsg.set('HELPERS.EVENT_DATES_INVALID');
            return;
        }
        const request: HelperEventRequest = {
            ...this.form,
            registrationDeadline: this.form.registrationDeadline || null,
            description: this.form.description?.trim() || null,
        };
        this.isSaving.set(true);
        const call$ = this.editingId == null
            ? this.helperEventService.create(request)
            : this.helperEventService.update(this.editingId, request);
        call$.subscribe({
            next: () => {
                this.isSaving.set(false);
                this.cancel();
                this.load();
            },
            error: (error: HttpErrorResponse) => {
                this.isSaving.set(false);
                this.errorMsg.set(error.status === 400 ? 'HELPERS.EVENT_DATES_INVALID' : 'HELPERS.EVENT_SAVE_FAILED');
            }
        });
    }

    public remove(event: HelperEvent): void {
        if (!window.confirm(this.translate.instant('HELPERS.EVENT_DELETE_CONFIRM', { name: event.name }))) {
            return;
        }
        this.helperEventService.delete(event.id).subscribe({
            next: () => this.load(),
            error: (error: HttpErrorResponse) =>
                this.errorMsg.set(error.status === 409 ? 'HELPERS.EVENT_HAS_SIGNUPS' : 'HELPERS.EVENT_SAVE_FAILED')
        });
    }
}
