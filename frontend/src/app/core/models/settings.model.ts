/** Where the values in effect come from (ticket #74). */
export type SettingsSource = 'DATABASE' | 'ENVIRONMENT';

export interface FtpSettings {
    source: SettingsSource;
    enabled: boolean;
    host: string | null;
    port: number;
    username: string | null;
    passwordSet: boolean;
    secure: boolean;
    remoteDirectory: string;
    filePattern: string;
    failureMailTo: string | null;
    updatedAt: string | null;
    updatedBy: string | null;
    encryptionAvailable: boolean;
}

/** Empty or missing password keeps the stored one. */
export interface FtpSettingsRequest {
    enabled: boolean;
    host: string | null;
    port: number;
    username: string | null;
    password?: string | null;
    secure: boolean;
    remoteDirectory: string;
    filePattern: string;
    failureMailTo: string | null;
}

export interface MailSettings {
    source: SettingsSource;
    host: string;
    port: number;
    username: string | null;
    passwordSet: boolean;
    auth: boolean;
    starttls: boolean;
    ssl: boolean;
    fromAddress: string | null;
    updatedAt: string | null;
    updatedBy: string | null;
    encryptionAvailable: boolean;
}

export interface MailSettingsRequest {
    host: string;
    port: number;
    username: string | null;
    password?: string | null;
    auth: boolean;
    starttls: boolean;
    ssl: boolean;
    fromAddress: string | null;
}

export interface ConnectionTestResult {
    ok: boolean;
    message: string;
}

/** Daily printout for the Flugvorbereitungsraum (ticket #68). */
export interface PrintSettings {
    enabled: boolean;
    failureMailTo: string | null;
    tokenSet: boolean;
    lastSeenAt: string | null;
}

export interface PrintJob {
    id: number;
    flightDate: string;
    category: 'UL' | 'HG_GS' | 'ALL';
    title: string;
    fileName: string;
    flightCount: number;
    createdAt: string;
    printedAt: string | null;
    failureMailedAt: string | null;
}
