/** lazybuiltin.js for an engine without Node: nothing is available, and using
 *  it says so. The phone's host does files, network and programs, not this code. */
const none = (name) => { throw new Error(`"${name}" does not exist in the phone's engine`) }
export const lazyBuiltin = (name) => new Proxy({}, { get: () => none(name) })
export const loadBuiltin = lazyBuiltin
export const lazyExport = (name, key) => () => none(`${name}.${key}`)
