const fields = {
  education: [['institution', 'Institution'], ['degree', 'Degree or course']],
  experience: [['company', 'Company'], ['role', 'Role']],
};

export default function HistoryEditor({ kind, entries, onChange }) {
  const title = kind === 'education' ? 'Education' : 'Experience';

  function update(index, field, value) {
    onChange(entries.map((entry, position) => position === index ? { ...entry, [field]: value } : entry));
  }

  function add() {
    onChange([...entries, { ...Object.fromEntries(fields[kind].map(([key]) => [key, ''])),
      startDate: '', endDate: '' }]);
  }

  return (
    <section className="profile-section" aria-label={title}>
      <h2>{title}</h2>
      <p className="hint">{kind === 'education' ? 'Where you learned and what you studied.' : 'The teams and roles that shaped your work.'}</p>
      {entries.map((entry, index) => (
        <fieldset className="history-entry" key={index}>
          <legend>{title} {index + 1}</legend>
          <div className="field-grid">
            {fields[kind].map(([key, label]) => (
              <label key={key}>{label}
                <input required maxLength={160} value={entry[key]}
                  onChange={event => update(index, key, event.target.value)} />
              </label>
            ))}
            <label>Start date
              <input required type="date" value={entry.startDate}
                onChange={event => update(index, 'startDate', event.target.value)} />
            </label>
            <label>End date (leave blank if ongoing)
              <input type="date" min={entry.startDate || undefined} value={entry.endDate || ''}
                onChange={event => update(index, 'endDate', event.target.value)} />
            </label>
          </div>
          <button type="button" className="text-button"
            aria-label={`Remove ${title.toLowerCase()} ${index + 1}`}
            onClick={() => onChange(entries.filter((_, position) => position !== index))}>Remove entry</button>
        </fieldset>
      ))}
      <button type="button" className="secondary-button" disabled={entries.length >= 10}
        onClick={add}>Add {title.toLowerCase()}</button>
    </section>
  );
}
