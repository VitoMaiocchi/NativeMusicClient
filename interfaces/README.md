# :interfaces

The contract hub. Depends on nothing, and every other module depends on it.

Everything in here is a declaration: the three interfaces (`MediaLibrary`,
`ImageSource`, `Player`) and the types they exchange, in `types/`. No
implementations, no networking, no UI.

Rules the declarations carry:

- **Types are complete.** No nullable fields, no placeholders. Anything the
  server returns half-known is dropped or filled in at the mapping layer, so a
  screen never has to render around a missing field.
- **Long lists are paged, short lists are not.** Lists that can grow unbounded
  come back as `PagingData`, lists that always fit at once as a plain `List`.
- **Rows are lazy.** `TrackListItem` names one occurrence in a list and resolves
  its track on demand, so a long list can be handed over unloaded.

Implementation notes for each interface live in the module that implements it.
Where the modules sit and what may depend on what: see `ARCHITECTURE.md`.
